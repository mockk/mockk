package io.mockk.proxy.jvm.advice

import java.lang.reflect.GenericArrayType
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.TypeVariable
import java.lang.reflect.WildcardType

/**
 * Tells whether one method overrides another when their erased signatures differ.
 *
 * `foo(value: Int)` overrides `foo(value: T)` of a `Base<Int>`, but the first takes an `int` and the
 * second an `Object`. Related parameter types are no proof: `foo(value: String)` is an overload of
 * `foo(value: Any)`. The signatures of an override only differ in the type parameters of the
 * overridden method, and the compiler generates a bridge that has the signature of the overridden
 * method and forwards to the overriding one.
 */
internal object OverrideChecker {
    fun overrides(
        method: Method,
        overridden: Method,
    ): Boolean =
        method.parameterCount == overridden.parameterCount &&
            method.unmangledName == overridden.unmangledName &&
            (overridden.genericParameterTypes + overridden.genericReturnType).any { it.isTypeParameter } &&
            overridden.declaringClass.isAssignableFrom(method.declaringClass) &&
            method.replacesTypeParametersOf(overridden) &&
            method.declaringClass.hierarchy().any { clazz ->
                clazz.declaredMethods.any { it.isBridge && it.hasSignatureOf(overridden) && it.forwardsTo(method) }
            }

    private fun Method.replacesTypeParametersOf(overridden: Method): Boolean {
        val typeArguments = declaringClass.typeArguments()

        fun Class<*>.replaces(type: Type) = type.isTypeParameter && replaces(type, typeArguments, isBridge)

        val parameters = parameterTypes.zip(overridden.genericParameterTypes)
        if (parameterTypes.contentEquals(overridden.parameterTypes)) {
            // Only the name differs, because a type parameter stands for a value class.
            return (parameters + (returnType to overridden.genericReturnType)).any { (type, genericType) -> type.replaces(genericType) }
        }

        return parameters.withIndex().all { (i, parameter) ->
            val (type, genericType) = parameter
            type == overridden.parameterTypes[i] || type.replaces(genericType)
        }
    }

    private fun Class<*>.replaces(
        typeParameter: Type,
        typeArguments: Map<TypeVariable<*>, Class<*>>,
        inBridge: Boolean,
    ): Boolean {
        // Unknown for a type parameter of an outer class or of the method itself.
        if (typeParameter is TypeVariable<*> && typeParameter !in typeArguments) {
            return true
        }

        val typeArgument = typeParameter.erase(typeArguments)
        return objectType == typeArgument.objectType ||
            this == typeArgument.unboxedValueClassType ||
            // A bridge can have the type of a class between the two.
            (inBridge && isAssignableFrom(typeArgument))
    }

    private fun Method.forwardsTo(method: Method): Boolean {
        val candidates = declaringClass.declaredMethods.filter { !it.isBridge && it.fits(this) }
        // Without a candidate the bridge calls an inherited method or the default one of an interface.
        return if (candidates.isEmpty()) method.fits(this) else candidates.any { it.hasSignatureOf(method) }
    }

    private val Type.isTypeParameter: Boolean
        get() = this is TypeVariable<*> || this is GenericArrayType

    // Kotlin appends a hash to the name of a method that takes a value class.
    private val Method.unmangledName: String
        get() = name.substringBefore('-')

    private fun Method.hasSignatureOf(method: Method): Boolean = name == method.name && parameterTypes.contentEquals(method.parameterTypes)

    // The parameters of a mangled method are unboxed, so they are not related to those of the bridge.
    private fun Method.fits(bridge: Method): Boolean =
        !Modifier.isStatic(modifiers) &&
            parameterCount == bridge.parameterCount &&
            unmangledName == bridge.unmangledName &&
            (
                name != bridge.name ||
                    parameterTypes.zip(bridge.parameterTypes).all { (type, bridgeType) ->
                        bridgeType.objectType.isAssignableFrom(type.objectType)
                    }
            )

    private fun Class<*>.hierarchy(visited: MutableSet<Class<*>> = linkedSetOf()): Set<Class<*>> {
        if (visited.add(this)) {
            superclass?.hierarchy(visited)
            interfaces.forEach { it.hierarchy(visited) }
        }
        return visited
    }

    /** The classes that this class gives to the type parameters of its supertypes. */
    private fun Class<*>.typeArguments(): Map<TypeVariable<*>, Class<*>> {
        val typeArguments = mutableMapOf<TypeVariable<*>, Class<*>>()
        for (clazz in hierarchy()) {
            for (supertype in listOfNotNull(clazz.genericSuperclass) + clazz.genericInterfaces) {
                if (supertype is ParameterizedType) {
                    supertype
                        .erase(typeArguments)
                        .typeParameters
                        .zip(supertype.actualTypeArguments)
                        .forEach { (parameter, argument) -> typeArguments[parameter] = argument.erase(typeArguments) }
                }
            }
        }
        return typeArguments
    }

    private fun Type.erase(typeArguments: Map<TypeVariable<*>, Class<*>>): Class<*> =
        when (this) {
            is Class<*> -> this
            is ParameterizedType -> rawType as Class<*>
            is GenericArrayType ->
                java.lang.reflect.Array
                    .newInstance(genericComponentType.erase(typeArguments), 0)
                    .javaClass
            is WildcardType -> upperBounds.first().erase(typeArguments)
            is TypeVariable<*> -> typeArguments[this] ?: bounds.first().erase(typeArguments)
            else -> Any::class.java
        }

    private val Class<*>.objectType: Class<*>
        get() = if (isPrimitive) kotlin.javaObjectType else this

    private val Class<*>.unboxedValueClassType: Class<*>?
        get() = declaredMethods.firstOrNull { it.name == "unbox-impl" }?.returnType
}
