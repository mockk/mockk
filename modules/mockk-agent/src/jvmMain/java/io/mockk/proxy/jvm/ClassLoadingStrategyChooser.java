package io.mockk.proxy.jvm;

import net.bytebuddy.dynamic.loading.ClassInjector;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class ClassLoadingStrategyChooser {
    private static final Method PRIVATE_LOOKUP_IN;
    private static final Object LOOKUP;

    static {
        Method privateLookupIn;
        Object lookup;
        try {
            Class<?> methodHandles = Class.forName("java.lang.invoke.MethodHandles");
            lookup = methodHandles.getMethod("lookup").invoke(null);
            privateLookupIn = methodHandles.getMethod(
                "privateLookupIn",
                Class.class,
                Class.forName("java.lang.invoke.MethodHandles$Lookup")
            );
        } catch (Exception e) {
            privateLookupIn = null;
            lookup = null;
        }
        PRIVATE_LOOKUP_IN = privateLookupIn;
        LOOKUP = lookup;
    }

    public static <T> ClassLoadingStrategy<ClassLoader> chooseClassLoadingStrategy(Class<T> type) {
        try {
            final ClassLoadingStrategy<ClassLoader> strategy;
            if (!isJdkOwnedType(type) &&
                    ClassInjector.UsingLookup.isAvailable() &&
                PRIVATE_LOOKUP_IN != null && LOOKUP != null) {
                Object privateLookup = PRIVATE_LOOKUP_IN.invoke(null, type, LOOKUP);
                strategy = ClassLoadingStrategy.UsingLookup.of(privateLookup);
            } else if (ClassInjector.UsingReflection.isAvailable()) {
                strategy = ClassLoadingStrategy.Default.INJECTION.with(type.getProtectionDomain());
            } else {
                strategy = ClassLoadingStrategy.Default.WRAPPER.with(type.getProtectionDomain());
            }
            return strategy;
        } catch (InvocationTargetException | IllegalAccessException e) {
            throw new IllegalStateException(
                "Failed to invoke 'privateLookupIn' method from java.lang.invoke.MethodHandles$Lookup.",
                e
            );
        }
    }

    /**
     * Returns {@code true} if the type is owned by the JDK itself: it is loaded either by the
     * bootstrap class loader ({@code java.*} types) or by the platform class loader that loads
     * the rest of the JDK modules (for example {@code org.w3c.dom} from {@code java.xml}).
     *
     * <p>A {@code privateLookupIn} into such a type fails on JDK 9+ because JDK modules are not
     * opened to unnamed modules, so proxy classes for these types must skip the lookup-based
     * strategy and be defined in a wrapping class loader instead.
     */
    private static boolean isJdkOwnedType(Class<?> type) {
        ClassLoader typeLoader = type.getClassLoader();
        return typeLoader == null ||
            typeLoader == ClassLoader.getSystemClassLoader().getParent() ||
            type.getName().startsWith("java.") ||
            type.getName().startsWith("javax.");
    }
}
