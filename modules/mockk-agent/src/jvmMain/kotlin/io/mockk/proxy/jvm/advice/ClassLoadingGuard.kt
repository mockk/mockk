package io.mockk.proxy.jvm.advice

/**
 * Detects objects the JDK creates while it looks up a class or a service on the classpath, so a
 * constructor mock can leave them alone.
 *
 * The class loader creates a [java.io.File] and a [java.net.URL] for the classpath entries it
 * reads. Handing them to the constructor mock handler makes the handler load its own classes,
 * which creates the next `File`, until the stack overflows (issue #603). Stubbed answers must not
 * reach them either: a class loader that is told every file exists cannot load classes anymore.
 *
 * Other objects created by JDK code, like the `URL` returned by `URI.toURL()`, are still mocked.
 */
internal object ClassLoadingGuard {
    private val walker: StackWalker? =
        try {
            StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
        } catch (_: Throwable) {
            // JDK 8 has no StackWalker
            null
        }

    /**
     * Loads everything [isCreatedByClassLoading] needs. Has to be called before a constructor is
     * instrumented, as loading a class from inside the check would call the check again.
     */
    fun prepare() {
        isCreatedByClassLoading(Any::class.java)
    }

    /**
     * Returns `true` when the constructor of [cls] that is running was called by the JDK's class
     * loading code. Only the JDK frames directly above the constructor are inspected.
     */
    fun isCreatedByClassLoading(cls: Class<*>): Boolean =
        walker?.walk { frames ->
            var constructorSeen = false
            var result = false
            for (frame in frames) {
                val caller = frame.declaringClass
                if (caller === cls && frame.methodName == "<init>") {
                    constructorSeen = true
                } else if (constructorSeen) {
                    if (!isJdkClass(caller)) break
                    if (isClassLoadingCode(caller)) {
                        result = true
                        break
                    }
                }
            }
            result
        } ?: false

    private fun isJdkClass(cls: Class<*>): Boolean {
        val loader = cls.classLoader
        return loader == null || loader === ClassLoader.getPlatformClassLoader()
    }

    private fun isClassLoadingCode(cls: Class<*>): Boolean =
        ClassLoader::class.java.isAssignableFrom(cls) ||
            cls.name.startsWith("jdk.internal.loader.") ||
            // reads the provider files of the classpath, outside of any class loader method.
            // The providers themselves are created by another nested class and are still mocked.
            cls.name.startsWith("java.util.ServiceLoader\$LazyClassPathLookupIterator")
}
