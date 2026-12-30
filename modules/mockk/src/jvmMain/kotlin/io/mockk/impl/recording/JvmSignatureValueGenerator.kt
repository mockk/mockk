package io.mockk.impl.recording

import io.mockk.core.ValueClassSupport.boxedClass
import io.mockk.impl.instantiation.AbstractInstantiator
import io.mockk.impl.instantiation.AnyValueGenerator
import io.mockk.impl.isJvmInlineValueClass
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger
import kotlin.jvm.internal.Reflection
import kotlin.reflect.KClass
import kotlin.reflect.full.cast
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.jvm.isAccessible

class JvmSignatureValueGenerator(
    val rnd: Random,
) : SignatureValueGenerator {
    private val classSignatureCounter = AtomicInteger()

    override fun <T : Any> signatureValue(
        cls: KClass<T>,
        anyValueGeneratorProvider: () -> AnyValueGenerator,
        instantiator: AbstractInstantiator,
    ): T {
        if (cls.isJvmInlineValueClass()) {
            return instantiator.instantiateViaInstanceFactoryRegistry(cls) {
                val valueClass = cls.boxedClass
                val valueSignature = signatureValue(valueClass, anyValueGeneratorProvider, instantiator)
                boxSignature(cls, valueClass, valueSignature)
            }
        }

        return cls.cast(instantiate(cls, anyValueGeneratorProvider, instantiator))
    }

    private fun <T : Any> boxSignature(
        cls: KClass<T>,
        valueClass: KClass<*>,
        valueSignature: Any,
    ): T {
        val boxMethod = cls.java.declaredMethods.firstOrNull { it.name == "box-impl" && it.parameterCount == 1 }
        if (boxMethod == null) {
            val constructor = cls.primaryConstructor!!.apply { isAccessible = true }
            return constructor.call(valueSignature)
        }

        // A matcher signature only identifies an argument during recording. Boxing the
        // generated value must not run the user's constructor validation.
        // A nested value class may be stored boxed (for example, a nullable Int-backed
        // value class). Otherwise its unbox method yields the exact JVM representation.
        val argument =
            if (valueClass.isValue && boxMethod.parameterTypes[0] != valueClass.java) {
                valueClass.java
                    .getDeclaredMethod("unbox-impl")
                    .apply { isAccessible = true }
                    .invoke(valueSignature)
            } else {
                valueSignature
            }
        boxMethod.isAccessible = true
        return cls.cast(boxMethod.invoke(null, argument))
    }

    private fun <T : Any> instantiate(
        cls: KClass<T>,
        anyValueGeneratorProvider: () -> AnyValueGenerator,
        instantiator: AbstractInstantiator,
    ): Any =
        when (cls) {
            Boolean::class -> rnd.nextBoolean()
            Byte::class -> rnd.nextInt().toByte()
            Short::class -> rnd.nextInt().toShort()
            Character::class -> rnd.nextInt().toChar()
            Integer::class -> rnd.nextInt()
            Long::class -> generateSafeLong()
            Float::class -> rnd.nextFloat()
            Double::class -> rnd.nextDouble()
            String::class -> rnd.nextLong().toString(16)
            Class::class -> nextClassSignature()
            KClass::class -> nextKClassSignature()

            else ->
                if (cls.isSealed) {
                    cls.sealedSubclasses.firstNotNullOfOrNull {
                        if (it.isJvmInlineValueClass()) {
                            sealedValueClassSignature(it, anyValueGeneratorProvider, instantiator)
                        } else {
                            instantiate(it, anyValueGeneratorProvider, instantiator)
                        }
                    } ?: error("Unable to create proxy for sealed class $cls, available subclasses: ${cls.sealedSubclasses}")
                } else if (cls.java.name in EmptySingletonTypeNames) {
                    instantiator.instantiate(cls)
                } else {
                    @Suppress("UNCHECKED_CAST")
                    anyValueGeneratorProvider().anyValue(cls, isNullable = false) {
                        instantiator.instantiate(cls)
                    } as T
                }
        }

    /**
     * A value class instantiated without its constructor has a zeroed underlying value, and since value class
     * signatures are compared by that value, two `any()` matchers of the same sealed type would get equal signatures.
     * The value class is built from a random underlying value instead, falling back to plain instantiation
     * when its constructor rejects that value.
     * See: https://github.com/mockk/mockk/issues/1264
     */
    private fun <T : Any> sealedValueClassSignature(
        cls: KClass<T>,
        anyValueGeneratorProvider: () -> AnyValueGenerator,
        instantiator: AbstractInstantiator,
    ): Any =
        runCatching { signatureValue(cls, anyValueGeneratorProvider, instantiator) }
            .getOrElse { instantiate(cls, anyValueGeneratorProvider, instantiator) }

    /**
     * `Class` is final and can't be instantiated, so every `any<Class<*>>()` used to get `Object::class.java`
     * as its signature, and two such matchers in the same call could not be told apart.
     * Array classes of increasing dimension give each matcher a distinct `Class` instance.
     * See: https://github.com/mockk/mockk/issues/1263
     */
    private fun nextClassSignature(): Class<*> {
        val dimensions = Math.floorMod(classSignatureCounter.getAndIncrement(), MAX_ARRAY_DIMENSIONS) + 1
        return java.lang.reflect.Array
            .newInstance(Any::class.java, *IntArray(dimensions))
            .javaClass
    }

    /**
     * `KClass` is an interface, so the generic instantiation path yields an Objenesis synthetic subclass
     * that does not implement its abstract reflection getters, and the eager invocation formatting of such
     * a signature threw and caught an AbstractMethodError on every recording.
     * A fresh placeholder reflection object per matcher keeps the reference-identity signature bookkeeping
     * intact and is safe to format, with or without kotlin-reflect.
     * See: https://github.com/mockk/mockk/issues/1605
     */
    private fun nextKClassSignature(): KClass<Any> = Reflection.createKotlinClass(Any::class.java)

    /**
     * Generates a Long value that is safe both as a Duration millisecond amount and as a Duration's
     * packed `rawValue`, which is what the value class primary constructor receives.
     *
     * The value is outside the denormalized millisecond range, and it is always even: bit 0 of the
     * packed `rawValue` selects the unit, so an odd value would be read as `value shr 1` milliseconds,
     * which is denormalized for the lower part of the range. An even value selects nanoseconds,
     * and `value shr 1` always fits in the nanosecond range.
     * See: https://github.com/mockk/mockk/issues/1401, https://github.com/mockk/mockk/issues/1568
     */
    private fun generateSafeLong(): Long {
        val value =
            if (rnd.nextBoolean()) {
                // Generate positive value in safe millisecond range
                nextLongInRange(MAX_NANOS_IN_MILLIS + 2, MAX_MILLIS)
            } else {
                // Generate negative value in safe millisecond range
                nextLongInRange(-MAX_MILLIS + 1, -MAX_NANOS_IN_MILLIS)
            }
        // Clearing bit 0 rounds towards negative infinity, the bounds above keep the result in range
        return value and 1L.inv()
    }

    /**
     * Generates a random Long value in the range [origin, bound).
     * This is a Java 8 compatible alternative to Random.nextLong(long, long) which was added in Java 17.
     *
     * Note: This implementation prioritizes simplicity and Java 8 compatibility over perfect uniformity.
     * For the purpose of signature value generation (avoiding denormalized Duration ranges),
     * this is sufficient.
     */
    private fun nextLongInRange(
        origin: Long,
        bound: Long,
    ): Long {
        require(origin < bound) { "origin ($origin) must be less than bound ($bound)" }
        val range = bound - origin
        // Use nextLong() and modulo to stay in range, then add origin
        // Math.floorMod handles negative values correctly
        return origin + Math.floorMod(rnd.nextLong(), range)
    }

    companion object {
        // Duration internal constants (mirrored from kotlin.time.Duration)
        // See: https://github.com/JetBrains/kotlin/blob/master/libraries/stdlib/src/kotlin/time/Duration.kt
        private const val NANOS_IN_MILLIS = 1_000_000L
        private const val MAX_NANOS = Long.MAX_VALUE / 2 / NANOS_IN_MILLIS * NANOS_IN_MILLIS - 1
        private const val MAX_MILLIS = Long.MAX_VALUE / 2
        internal const val MAX_NANOS_IN_MILLIS = MAX_NANOS / NANOS_IN_MILLIS

        // JvmAnyValueGenerator returns the shared empty instance for these types. A signature is compared
        // by reference, so each matcher needs an instance of its own. Matched by name, because Android
        // has these classes only from API 24 up.
        private val EmptySingletonTypeNames =
            setOf(
                "java.util.Optional",
                "java.util.OptionalInt",
                "java.util.OptionalLong",
                "java.util.OptionalDouble",
            )

        // JVM limit on the number of array dimensions
        private const val MAX_ARRAY_DIMENSIONS = 255
    }
}
