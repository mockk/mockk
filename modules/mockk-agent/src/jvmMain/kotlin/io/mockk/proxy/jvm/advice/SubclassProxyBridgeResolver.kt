package io.mockk.proxy.jvm.advice

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Records a subclass-proxy call that arrives through a supertype signature against the covariant
 * override the mock actually implements.
 *
 * Subclass proxies key their method graph by return type so Kotlin overloads that differ only in
 * the return descriptor each get an implementation (#1093). A covariant override is split by that
 * same key:
 *
 * ```
 * interface Base { val series: BaseSeries }
 * interface Sub : Base { override val series: SubSeries }
 * ```
 *
 * `Base.getSeries(): BaseSeries` and `Sub.getSeries(): SubSeries` become two proxy methods. A
 * stub recorded against one is then missed by a call through the other, and a relaxed mock
 * answers with its default instead. Kotlin does not emit a bridge for this pair (neither on the
 * interface nor on an abstract class override), so the two methods are not tied together at the
 * bytecode level either.
 *
 * A real instance dispatches both signatures to the overriding method. This resolver does the
 * same for the recorded call. It prefers a compiler bridge with the intercepted signature when
 * one exists (a Java override, or a Kotlin interface compiled with `-Xjvm-default=all`), and
 * otherwise takes the nearest method with the same name and parameter types and a narrower
 * return type. Return-type-only overloads stay distinct: neither return type is a subtype of
 * the other, so they never match.
 *
 * Public only because the Java advice in `io.mockk.proxy.jvm.advice.jvm` calls it. It is not
 * part of MockK's agent API.
 */
object SubclassProxyBridgeResolver {
    /**
     * Per proxy class, the method each intercepted method is recorded against. A method maps to
     * itself when no covariant override applies. [ClassValue] drops the entry with the proxy
     * class, so the cache does not pin the class loader after the mock is gone.
     */
    private val overridesByProxyClass =
        object : ClassValue<MutableMap<Method, Method>>() {
            override fun computeValue(type: Class<*>): MutableMap<Method, Method> = ConcurrentHashMap()
        }

    /**
     * @return the method a call to [method] on [self] should be recorded against. That is the
     * overriding method when [method] is a supertype signature of a covariant override, and
     * [method] itself when there is no such override or [arguments] do not fit the override.
     */
    fun resolve(
        self: Any,
        method: Method,
        arguments: Array<Any?>,
    ): Method {
        val resolved =
            overridesByProxyClass
                .get(self.javaClass)
                .computeIfAbsent(method) { findOverride(self.javaClass, it) ?: it }

        return if (resolved === method || BridgeMethodResolver.acceptsArguments(resolved, arguments)) {
            resolved
        } else {
            method
        }
    }

    private fun findOverride(
        proxyClass: Class<*>,
        method: Method,
    ): Method? {
        if (Modifier.isStatic(method.modifiers)) {
            return null
        }
        if (method.isBridge) {
            return BridgeMethodResolver.findBridgedMethod(method)
        }

        // The generated proxy declares no compiler bridges of its own. Search the mocked type
        // and its supertypes, nearest first, so the most specific override wins.
        val overridingTypes = supertypesNearestFirst(proxyClass).filter { it.overrides(method) }

        overridingTypes
            .firstNotNullOfOrNull { type ->
                type.declaredMethods
                    .firstOrNull { it.isBridgeWithSignatureOf(method) }
                    ?.let { BridgeMethodResolver.findBridgedMethod(it) }
            }?.let { return it }

        return overridingTypes.firstNotNullOfOrNull { type ->
            type.declaredMethods.firstOrNull { it.isCovariantOverrideOf(method) }
        }
    }

    /** Whether this type is a strict subtype of [method]'s declaring type, so it can override it. */
    private fun Class<*>.overrides(method: Method): Boolean = this != method.declaringClass && method.declaringClass.isAssignableFrom(this)

    private fun supertypesNearestFirst(proxyClass: Class<*>): List<Class<*>> {
        val result = LinkedHashSet<Class<*>>()
        val queue = ArrayDeque<Class<*>>()
        queue.addDirectSupertypesOf(proxyClass)
        while (queue.isNotEmpty()) {
            val type = queue.removeFirst()
            if (result.add(type)) {
                queue.addDirectSupertypesOf(type)
            }
        }
        return result.toList()
    }

    private fun Method.isCovariantOverrideOf(method: Method): Boolean =
        !isBridge &&
            !Modifier.isStatic(modifiers) &&
            name == method.name &&
            returnType != method.returnType &&
            method.returnType.isAssignableFrom(returnType) &&
            parameterTypes.contentEquals(method.parameterTypes)

    private fun ArrayDeque<Class<*>>.addDirectSupertypesOf(type: Class<*>) {
        type.superclass?.let { add(it) }
        addAll(type.interfaces)
    }

    private fun Method.isBridgeWithSignatureOf(method: Method): Boolean =
        isBridge &&
            !Modifier.isStatic(modifiers) &&
            name == method.name &&
            returnType == method.returnType &&
            parameterTypes.contentEquals(method.parameterTypes)
}
