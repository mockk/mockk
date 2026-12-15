package io.mockk.proxy.jvm.transformation

import io.mockk.proxy.MockKAgentException
import io.mockk.proxy.MockKAgentLogger
import io.mockk.proxy.MockKProxyDelegate
import io.mockk.proxy.jvm.ClassLoadingStrategyChooser
import io.mockk.proxy.jvm.advice.ProxyAdviceId
import io.mockk.proxy.jvm.advice.jvm.JvmMockKDelegateProxyInterceptor
import io.mockk.proxy.jvm.advice.jvm.JvmMockKProxyInterceptor
import io.mockk.proxy.jvm.advice.jvm.MockHandlerMap
import io.mockk.proxy.jvm.dispatcher.JvmMockKDispatcher
import net.bytebuddy.ByteBuddy
import net.bytebuddy.TypeCache
import net.bytebuddy.description.method.MethodDescription
import net.bytebuddy.description.modifier.Visibility
import net.bytebuddy.dynamic.DynamicType
import net.bytebuddy.dynamic.loading.MultipleParentClassLoader
import net.bytebuddy.dynamic.scaffold.MethodGraph
import net.bytebuddy.implementation.FieldAccessor
import net.bytebuddy.implementation.Implementation
import net.bytebuddy.implementation.MethodDelegation
import net.bytebuddy.implementation.attribute.MethodAttributeAppender
import net.bytebuddy.implementation.bind.annotation.TargetMethodAnnotationDrivenBinder
import net.bytebuddy.matcher.ElementMatchers.any
import net.bytebuddy.matcher.ElementMatchers.isAbstract
import net.bytebuddy.matcher.ElementMatchers.isDefaultFinalizer
import net.bytebuddy.matcher.ElementMatchers.isSynthetic
import net.bytebuddy.matcher.ElementMatchers.named
import net.bytebuddy.matcher.ElementMatchers.not
import java.io.File
import java.io.Serializable
import java.lang.Thread.currentThread
import java.util.concurrent.atomic.AtomicLong
import kotlin.Metadata

internal class SubclassInstrumentation(
    private val log: MockKAgentLogger,
    private val handlers: MockHandlerMap,
    private val byteBuddy: ByteBuddy,
) {
    private val proxyClassCache = TypeCache<CacheKey>(TypeCache.Sort.WEAK)

    /**
     * Proxy generation runs entirely inside the monitor handed to [proxyClassCache.findOrInsert]:
     * Byte Buddy wraps the resolver in `synchronized (monitor)`, and the resolver defines the
     * generated proxy class, which runs every registered transformer. Passing the mocked type's
     * class loader keeps the app class loader monitor locked across all of that, and a
     * transformer that synchronizes on the class loader itself (AspectJ's LTW `Aj.preProcess`
     * does) deadlocks against another weaving thread holding the weaver lock only while waiting
     * for the class loader monitor (#1237). A MockK-owned monitor keeps the same
     * single-generation-per-key guarantee - the cache re-checks inside the synchronized block -
     * without ever holding the class loader monitor across the generation.
     */
    private val generationMonitor = Any()
    private lateinit var interceptor: JvmMockKProxyInterceptor
    private lateinit var delegateInterceptor: JvmMockKDelegateProxyInterceptor

    /**
     * The graph compiler for subclass proxies: methods are keyed by name, parameter types *and*
     * return type ([Harmonizer.ForJVMMethod]), and `finalize()` declared by `java.lang.Object` is
     * kept out of the way of interface-declared methods of the same name (#1212).
     *
     * The return-type-aware key matters because Kotlin legally emits overloads that differ only in
     * their return descriptors: `invoke(FeatureFlag<Boolean>): Boolean` and
     * `invoke(FeatureFlag<String>): String` both compile to `invoke(FeatureFlag)` with the return
     * type as the only difference (#1093). A Java-hierarchy compiler ([Harmonizer.ForJavaMethod],
     * which [MethodGraph.Compiler.DEFAULT] is built from) merges methods by name and parameter
     * types alone, so the two abstract methods collapse into one graph node represented by one of
     * them, the generated `$Subclass` implements only that representative, and calling the other
     * overload fails with an [AbstractMethodError]. The inline instrumentation path already keys
     * its graph by return type (`InliningClassTransformer` builds it from
     * [MethodGraph.Compiler.forJVMHierarchy]), so the subclass path simply matches it.
     *
     * A covariant override is split by the same key (`Sub.getSeries(): SubSeries` beside
     * `Base.getSeries(): BaseSeries`). Those two descriptors are one member, and
     * `SubclassProxyBridgeResolver` records a call through either of them against the override.
     * Unrelated return types, as in the overload pair above, are left alone.
     *
     * `Object.finalize` filtering: an interface-declared `finalize()` taking no arguments and
     * returning `Unit` shares the `finalize()V` key with the concrete `Object.finalize` even under
     * the return-type-aware harmonizer. The node is represented by the concrete `Object` one,
     * which the ignore matcher below drops, and the whole node goes with it - the generated
     * `$Subclass` is left without an implementation of the interface method, failing with an
     * [AbstractMethodError] (non-`Unit` return) or an [IllegalAccessError] (`Unit` return, the
     * call falls through to the `protected` `Object.finalize`).
     *
     * Filtering methods *declared by* `java.lang.Object` out of the graph before resolution breaks
     * that merge. The interface-declared `finalize()` then gets a node of its own, represented by
     * itself, and is implemented like any other virtual method. `Object.finalize` itself is gone
     * from the graph, so it stays overridden by no proxy and garbage collection keeps calling the
     * original finalizer - the JVM-level finalize semantics are untouched. Only the `Object`-declared
     * method is filtered: a class-level `finalize()` is declared by the class itself, keeps its node
     * and behaves exactly as before.
     */
    private val defaultFinalizerExcludingMethodGraphCompiler =
        MethodGraph.Compiler.Default.of(
            MethodGraph.Compiler.Default.Harmonizer.ForJVMMethod.INSTANCE,
            MethodGraph.Compiler.Default.Merger.Directional.LEFT,
            not<MethodDescription>(isDefaultFinalizer<MethodDescription>()),
        )

    /**
     * Byte Buddy ignores synthetic methods by default, so a subclass proxy would leave any abstract
     * method flagged `ACC_SYNTHETIC` unimplemented and fail with an [AbstractMethodError] when it is
     * called. Kotlin flags members annotated with `@JvmSynthetic` (including the `@get:`/`@set:`
     * targeted forms on a property) that way, so such members have to be intercepted like any other.
     *
     * Synthetic *concrete* methods keep being ignored. Bridge methods are the important ones here:
     * they are always generated with a body - as `default` methods on interfaces - even when the
     * method they delegate to is abstract, so ignoring them leaves them to forward to the real
     * signature, which is intercepted. Intercepting the bridges instead would record calls against
     * the erased signature.
     */
    private val ignoreMatcher =
        isSynthetic<MethodDescription>()
            .and(not(isAbstract()))
            .or(isDefaultFinalizer())

    private val subclassingByteBuddy =
        byteBuddy
            .with(defaultFinalizerExcludingMethodGraphCompiler)
            .ignore(ignoreMatcher)

    /**
     * The same builder as [subclassingByteBuddy], but with a method graph compiler that stands in
     * erasure-only method descriptions for methods whose generic signatures Byte Buddy cannot
     * resolve. Kotlin compiles a function taking a `@JvmInline` value class whose underlying type
     * is generic (e.g. Arrow's `NonEmptySet<out E>` over a `Set<E>`) into a name-mangled method
     * whose `Signature` attribute can carry a wildcard on a type variable that is not declared
     * anywhere Byte Buddy can see. Reflecting over such a method then blows up while Byte Buddy
     * writes the generated proxy method's attributes, and the proxy cannot be created (#1360,
     * #1410). The proxy methods are interceptor bridges that do not need generic signatures, so
     * dropping them for the affected methods produces a working proxy.
     *
     * Only used as a fallback when the regular builder fails; the regular builder keeps producing
     * proxies that carry the original generic signatures for everything that resolves.
     */
    private val signatureSanitizingSubclassingByteBuddy =
        byteBuddy
            .with(SignatureSanitizingMethodGraphCompiler(defaultFinalizerExcludingMethodGraphCompiler))
            .ignore(ignoreMatcher)

    init {
        class AdviceBuilder {
            fun build() {
                interceptor = JvmMockKProxyInterceptor(handlers)
                delegateInterceptor = JvmMockKDelegateProxyInterceptor(handlers)

                JvmMockKDispatcher.set(interceptor.id, interceptor)
                JvmMockKDispatcher.set(delegateInterceptor.id, delegateInterceptor)
            }
        }
        AdviceBuilder().build()
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> subclass(
        clazz: Class<T>,
        interfaces: Array<Class<*>>,
    ): Class<T> {
        val key = CacheKey(clazz, interfaces.toSet())
        val classLoader = clazz.classLoader
        val monitor = generationMonitor

        return proxyClassCache.findOrInsert(
            classLoader,
            key,
            { doInterceptedSubclassing(clazz, interfaces) },
            monitor,
        ) as Class<T>
    }

    /**
     * Builds a proxy standing in for an instance of a hidden class (e.g. a lambda compiled by
     * Kotlin 2 with `invokedynamic`, [#1313](https://github.com/mockk/mockk/issues/1313)).
     *
     * A hidden class can be neither subclassed nor instrumented: a subclass would have to
     * resolve the hidden class by name and fail with [NoClassDefFoundError], and
     * `Instrumentation.isModifiableClass` is `false` for it (JEP 371). The proxy therefore
     * subclasses the first interface the hidden class implements, implements the remaining
     * ones, and keeps the original instance in the field read by
     * [JvmMockKDelegateProxyInterceptor], so that "call original" requests can be forwarded
     * to it.
     *
     * The generated proxy implements [MockKProxyDelegate], which is how the original instance
     * reaches it after instantiation.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T> delegateSubclass(
        clazz: Class<T>,
        interfaces: Array<Class<*>>,
    ): Class<T> {
        val primaryInterface =
            primaryHiddenClassInterface(clazz, interfaces)
                ?: throw MockKAgentException(
                    "Failed to create proxy for hidden class $clazz.\n" +
                        "Hidden classes (e.g. lambdas compiled by Kotlin 2 with invokedynamic) implement no " +
                        "interface MockK could proxy instead. " +
                        "Compile with the `-Xlambdas=class` Kotlin compiler option to make the lambda class " +
                        "proxiable again.",
                )

        val extraInterfaces =
            (clazz.interfaces.toSet() - primaryInterface + interfaces.toSet()).toTypedArray()

        val key = CacheKey(clazz, extraInterfaces.toSet() + primaryInterface, delegate = true)
        val classLoader = clazz.classLoader
        val monitor = generationMonitor

        return proxyClassCache.findOrInsert(
            classLoader,
            key,
            { doDelegateSubclassing(primaryInterface, extraInterfaces) as Class<T> },
            monitor,
        ) as Class<T>
    }

    /**
     * The first non-marker interface the hidden class implements. The one-interface case is
     * the common one (the functional interface of the lambda); marker interfaces such as
     * `Serializable` are skipped when a better candidate exists.
     */
    private fun primaryHiddenClassInterface(
        clazz: Class<*>,
        moreInterfaces: Array<Class<*>>,
    ): Class<*>? =
        clazz.interfaces
            .firstOrNull { it != Serializable::class.java }
            ?: moreInterfaces.firstOrNull { it != Serializable::class.java }
            ?: clazz.interfaces.firstOrNull()
            ?: moreInterfaces.firstOrNull()

    private fun doDelegateSubclassing(
        primaryInterface: Class<*>,
        extraInterfaces: Array<Class<*>>,
    ): Class<*> {
        val resultClassLoader =
            MultipleParentClassLoader
                .Builder()
                .append(primaryInterface)
                .append(*extraInterfaces)
                .append(currentThread().contextClassLoader)
                .append(JvmMockKDelegateProxyInterceptor::class.java)
                .append(MockKProxyDelegate::class.java)
                .build(JvmMockKDelegateProxyInterceptor::class.java.classLoader)

        val interceptor =
            MethodDelegation
                .withDefaultConfiguration()
                .withBinders(
                    TargetMethodAnnotationDrivenBinder.ParameterBinder.ForFixedValue.OfConstant.of(
                        ProxyAdviceId::class.java,
                        delegateInterceptor.id,
                    ),
                ).to(JvmMockKDelegateProxyInterceptor::class.java)

        val type =
            subclassingByteBuddy
                .subclass(primaryInterface)
                .implement(*extraInterfaces)
                .implement(MockKProxyDelegate::class.java)
                .defineField(JvmMockKDelegateProxyInterceptor.ORIGINAL_FIELD, Any::class.java, Visibility.PRIVATE)
                // The last matching definition wins, so the catch-all interceptor goes first and
                // the delegate accessors stay out of the mocked calls.
                .method(any<Any>())
                .intercept(interceptor)
                .method(named<MethodDescription>("mockkSetOriginal"))
                .intercept(FieldAccessor.ofField(JvmMockKDelegateProxyInterceptor.ORIGINAL_FIELD))
                .method(named<MethodDescription>("mockkGetOriginal"))
                .intercept(FieldAccessor.ofField(JvmMockKDelegateProxyInterceptor.ORIGINAL_FIELD))
                .make()

        dumpIfRequested(type)

        return type
            .load(resultClassLoader, chooseClassLoadingStrategy(primaryInterface))
            .loaded
    }

    private fun <T> doInterceptedSubclassing(
        clazz: Class<T>,
        interfaces: Array<Class<*>>,
    ): Class<out T> {
        val resultClassLoader =
            MultipleParentClassLoader
                .Builder()
                .append(clazz)
                .append(*interfaces)
                .append(currentThread().contextClassLoader)
                .append(JvmMockKProxyInterceptor::class.java)
                .build(JvmMockKProxyInterceptor::class.java.classLoader)

        val interceptor =
            MethodDelegation
                .withDefaultConfiguration()
                .withBinders(
                    TargetMethodAnnotationDrivenBinder.ParameterBinder.ForFixedValue.OfConstant.of(
                        ProxyAdviceId::class.java,
                        interceptor.id,
                    ),
                ).to(JvmMockKProxyInterceptor::class.java)

        val type =
            try {
                buildProxyType(subclassingByteBuddy, clazz, interfaces, interceptor)
            } catch (original: Throwable) {
                try {
                    buildProxyType(signatureSanitizingSubclassingByteBuddy, clazz, interfaces, interceptor)
                } catch (sanitized: Throwable) {
                    log.trace(sanitized, "Signature-sanitized subclassing of $clazz failed as well")
                    throw original
                }
            }

        dumpIfRequested(type)

        return type
            .load(resultClassLoader, chooseClassLoadingStrategy(clazz))
            .loaded
    }

    private fun dumpIfRequested(type: DynamicType.Unloaded<*>) {
        try {
            val property = System.getProperty("io.mockk.classdump.path")
            if (property != null) {
                val nextIndex = classDumpIndex.incrementAndGet().toString()
                val storePath = File(File(property, "subclass"), nextIndex)
                type.saveIn(storePath)
            }
        } catch (ex: Exception) {
            log.trace(ex, "Failed to save file to a dump")
        }
    }

    /**
     * Builds the proxy type. The mocked type's annotations are carried over to the proxy, but
     * Kotlin's `@Metadata` stays out: it describes the mocked type, not the generated one, and
     * kotlin-reflect trusts it over the actual Java hierarchy - an interface proxy that keeps it
     * reports no implemented interfaces and fails `mock::class.isSubclassOf(Interface::class)`
     * (#1189). Without it kotlin-reflect falls back to the Java hierarchy, which is correct.
     */
    private fun <T> buildProxyType(
        byteBuddy: ByteBuddy,
        clazz: Class<T>,
        interfaces: Array<Class<*>>,
        interceptor: Implementation,
    ): DynamicType.Unloaded<out T> =
        byteBuddy
            .subclass(clazz)
            .implement(*interfaces)
            .annotateType(*clazz.annotations.filterNot { it is Metadata }.toTypedArray())
            .method(any<Any>())
            .intercept(interceptor)
            .attribute(MethodAttributeAppender.ForInstrumentedMethod.INCLUDING_RECEIVER)
            .make()

    private fun <T> chooseClassLoadingStrategy(clazz: Class<T>) = ClassLoadingStrategyChooser.chooseClassLoadingStrategy(clazz)

    companion object {
        val classDumpIndex = AtomicLong()
    }
}
