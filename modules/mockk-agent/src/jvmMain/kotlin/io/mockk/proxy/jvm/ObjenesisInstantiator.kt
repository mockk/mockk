package io.mockk.proxy.jvm

import io.mockk.proxy.MockKAgentException
import io.mockk.proxy.MockKAgentLogger
import io.mockk.proxy.MockKInstantiatior
import io.mockk.proxy.jvm.transformation.CacheKey
import net.bytebuddy.ByteBuddy
import net.bytebuddy.TypeCache
import net.bytebuddy.dynamic.DynamicType
import org.objenesis.ObjenesisStd
import org.objenesis.instantiator.ObjectInstantiator
import java.lang.reflect.Modifier
import java.util.Collections.synchronizedMap
import java.util.WeakHashMap
import kotlin.Metadata

class ObjenesisInstantiator(
    private val log: MockKAgentLogger,
    private val byteBuddy: ByteBuddy,
) : MockKInstantiatior {
    private val objenesis = ObjenesisStd(false)

    private val typeCache = TypeCache<CacheKey>(TypeCache.Sort.WEAK)

    private val instantiators = synchronizedMap(WeakHashMap<Class<*>, ObjectInstantiator<*>>())

    override fun <T> instance(cls: Class<T>): T {
        if (cls == Any::class.java) {
            @Suppress("UNCHECKED_CAST")
            return Any() as T
        } else if (HiddenClasses.isHidden(cls)) {
            // A hidden class cannot be instantiated by name: the JVM resolves the target of
            // the serialization-based instantiator by name and fails with NoClassDefFoundError.
            throw MockKAgentException(
                "Cannot instantiate hidden class $cls.\n" +
                    "Hidden classes (e.g. lambdas compiled by Kotlin 2 with invokedynamic) cannot be " +
                    "instantiated reflectively, subclassed or instrumented. " +
                    "Compile with the `-Xlambdas=class` Kotlin compiler option to make the lambda class " +
                    "proxiable again.",
            )
        } else if (!Modifier.isFinal(cls.modifiers)) {
            try {
                val instance = instantiateViaProxy(cls)
                if (instance != null) {
                    return instance
                }
            } catch (ex: MockKAgentException) {
                throw ex
            } catch (ex: Exception) {
                log.trace(
                    ex,
                    "Failed to instantiate via proxy " + cls + ". " +
                        "Doing objenesis instantiation",
                )
            }
        }

        return instanceViaObjenesis(cls)
    }

    /**
     * Instantiation proxy for abstract classes. The mocked type's annotations are carried over
     * to the proxy, but Kotlin's `@Metadata` stays out: it describes the mocked type, not the
     * generated one, and kotlin-reflect trusts it over the actual Java hierarchy - a proxy that
     * keeps it reports the mocked type's supertypes (an interface: none besides `Any`) instead
     * of its own (#1189).
     */
    private fun <T> instantiateViaProxy(cls: Class<T>): T? {
        val proxyCls =
            if (!Modifier.isAbstract(cls.modifiers)) {
                log.trace("Skipping instantiation subsclassing $cls because class is not abstract.")
                cls
            } else {
                log.trace("Instantiating $cls via subclass proxy")

                val classLoader = cls.classLoader
                typeCache.findOrInsert(
                    classLoader,
                    CacheKey(cls, setOf()),
                    {
                        byteBuddy
                            .subclass(cls)
                            .annotateType(*cls.annotations.filterNot { it is Metadata }.toTypedArray())
                            .make()
                            .loadNextTo(cls)
                            .loaded
                    },
                    classLoader ?: bootstrapMonitor,
                )
            }

        return cls.cast(instanceViaObjenesis(proxyCls))
    }

    /**
     * By default Byte Buddy defines the proxy in a class loader of its own, which puts it in
     * another runtime package than [cls]. A type that is not public cannot be extended from
     * there, so its proxy has to be defined in the class loader of the type itself (#865).
     */
    private fun <T> DynamicType.Unloaded<T>.loadNextTo(cls: Class<*>): DynamicType.Loaded<T> {
        val classLoader = cls.classLoader
        return if (classLoader == null || Modifier.isPublic(cls.modifiers)) {
            load(classLoader)
        } else {
            load(classLoader, ClassLoadingStrategyChooser.chooseClassLoadingStrategy(cls))
        }
    }

    private fun <T> instanceViaObjenesis(clazz: Class<T>): T {
        log.trace("Creating new empty instance of $clazz")

        try {
            return clazz.cast(getOrCreateInstantiator(allocatableClass(clazz)).newInstance())
        } catch (ex: Exception) {
            throw failedInstantiation(clazz, ex)
        } catch (ex: LinkageError) {
            throw failedInstantiation(clazz, ex)
        }
    }

    /**
     * An enum class whose constants have bodies is abstract, so objenesis cannot allocate it
     * (`InstantiationError`, #403, #473). A Kotlin enum nested in another class even gets here
     * without the subclass proxy: the compiler records it in the InnerClasses attribute as final
     * and not abstract, and `Class.getModifiers()` reports those flags. An instance of a
     * constant's body class is an instance of the enum class as well.
     */
    private fun allocatableClass(clazz: Class<*>): Class<*> =
        clazz.enumConstants?.firstNotNullOfOrNull { constant ->
            constant?.javaClass?.takeIf { it != clazz }
        } ?: clazz

    private fun <T> getOrCreateInstantiator(clazz: Class<T>): ObjectInstantiator<*> =
        instantiators[clazz] ?: let {
            objenesis.getInstantiatorOf(clazz).also {
                instantiators[clazz] = it
            }
        }

    /**
     * Allocating the instance initializes the class, so a mock cannot be created for a class
     * whose static initializer fails: on JDK 24+ the standard objenesis strategy fails while the
     * serialization constructor accessor is created (`ReflectionFactory.newConstructorForSerialization`
     * initializes the class), on older JDKs the failure surfaces from `newInstance` itself. The
     * initially reported error hides the real cause several levels deep — or, once the revert
     * retransformation of the class left in an erroneous state also fails, not at all (#1538) —
     * so report the initialization failure directly.
     */
    private fun <T> failedInstantiation(
        clazz: Class<T>,
        error: Throwable,
    ): MockKAgentException {
        val cause = linkageCause(error) ?: error
        return MockKAgentException(
            "Failed to create an instance of $clazz for mocking: the class could not be " +
                "initialized. Creating a mock instance runs the class's static initializer " +
                "(<clinit>), which failed, so mocks of this class cannot be created.",
            cause,
        )
    }

    private fun linkageCause(error: Throwable): Throwable? {
        var current: Throwable? = error
        while (current != null && current !== current.cause) {
            if (current is LinkageError) return current
            current = current.cause
        }
        return null
    }

    companion object {
        private val bootstrapMonitor = Any()
    }
}
