package io.mockk.proxy.jvm.advice

import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Finds the method a compiler-generated bridge method stands for.
 *
 * A bridge has the erased signature of an overridden member and the same name as the overriding
 * method, which is declared in the bridge's class or, for a visibility bridge, in a superclass.
 * Calls through a bridge are recorded against that method, so they match stubs and verifications
 * written against the member itself.
 */
internal object BridgeMethodResolver {
    /**
     * @return the method [bridge] stands for, or `null` when it cannot be determined unambiguously
     * or [arguments] do not fit its parameters. The bridge then keeps running its own body.
     */
    fun findBridgedMethod(
        bridge: Method,
        arguments: Array<Any?>,
    ): Method? =
        findBridgedMethod(bridge)
            ?.takeIf { it.accepts(arguments) }

    /** Whether [method] can be invoked with [arguments] without a cast or unboxing failure. */
    fun acceptsArguments(
        method: Method,
        arguments: Array<Any?>,
    ): Boolean = method.accepts(arguments)

    fun findBridgedMethod(bridge: Method): Method? = findCandidates(bridge).singleOrNull()

    /**
     * Whether [bridge] is the method a class inherits a default interface method body through. The
     * Kotlin compiler flags the method that calls the interface's `DefaultImpls` as a bridge, but no
     * other method stands behind it.
     */
    fun callsDefaultImpls(bridge: Method): Boolean =
        findCandidates(bridge).isEmpty() &&
            bridge.declaringClass.declaredMethods.none { !it.isBridge && it.name.startsWith("${bridge.name}-") } &&
            bridge.declaringClass.interfaces.any { it.defaultImplsDeclare(bridge) }

    private fun Class<*>.defaultImplsDeclare(bridge: Method): Boolean =
        declaredClasses.any { defaultImpls ->
            defaultImpls.simpleName == "DefaultImpls" &&
                defaultImpls.declaredMethods.any {
                    Modifier.isStatic(it.modifiers) &&
                        it.name == bridge.name &&
                        it.parameterTypes.contentEquals(arrayOf(this, *bridge.parameterTypes))
                }
        }

    private fun findCandidates(bridge: Method): List<Method> {
        var clazz: Class<*>? = bridge.declaringClass
        while (clazz != null) {
            val candidates = clazz.declaredMethods.filter { it.isBridgedBy(bridge) }
            if (candidates.isNotEmpty()) {
                return candidates
            }
            clazz = clazz.superclass
        }
        return emptyList()
    }

    private fun Method.isBridgedBy(bridge: Method): Boolean =
        !isBridge &&
            !Modifier.isStatic(modifiers) &&
            name == bridge.name &&
            parameterCount == bridge.parameterCount &&
            bridge.returnType.objectType.isAssignableFrom(returnType.objectType) &&
            parameterTypes.zip(bridge.parameterTypes).all { (type, bridgeType) ->
                bridgeType.objectType.isAssignableFrom(type.objectType)
            }

    private fun Method.accepts(arguments: Array<Any?>): Boolean =
        parameterTypes.size == arguments.size &&
            parameterTypes.zip(arguments).all { (type, argument) ->
                if (argument == null) !type.isPrimitive else type.objectType.isInstance(argument)
            }

    private val Class<*>.objectType: Class<*>
        get() = if (isPrimitive) kotlin.javaObjectType else this
}
