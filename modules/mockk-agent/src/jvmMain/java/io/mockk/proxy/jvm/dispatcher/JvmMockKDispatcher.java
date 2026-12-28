package io.mockk.proxy.jvm.dispatcher;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

public abstract class JvmMockKDispatcher {
    private static final Map<Long, JvmMockKDispatcher> DISPATCHER_MAP = new ConcurrentHashMap<>();

    public static JvmMockKDispatcher get(long id, Object obj) {
        if (obj == DISPATCHER_MAP) {
            return null;
        }

        return DISPATCHER_MAP.get(id);
    }

    public static void set(long id, JvmMockKDispatcher dispatcher) {
        DISPATCHER_MAP.put(id, dispatcher);
    }

    /**
     * Returns the method an inlined advice is running in.
     * <p>
     * Byte Buddy looks up the advice's <code>@Origin Method</code> by name and parameter types.
     * Kotlin can declare several methods that differ only in their return type, and the lookup
     * then returns the same one for all of them. The name of the return type is written into each
     * method when it is instrumented, so it tells them apart.
     * <p>
     * A bridge method also differs only in the return type from the method it bridges. Its calls
     * keep being handled as calls to the bridged method.
     */
    public static Method exactMethod(Method method, String returnTypeName) {
        if (method.getReturnType().getName().equals(returnTypeName)) {
            return method;
        }

        for (Method candidate : method.getDeclaringClass().getDeclaredMethods()) {
            if (!candidate.isBridge()
                    && candidate.getReturnType().getName().equals(returnTypeName)
                    && candidate.getName().equals(method.getName())
                    && Arrays.equals(candidate.getParameterTypes(), method.getParameterTypes())) {
                return candidate;
            }
        }

        return method;
    }

    public abstract Callable<?> handler(
            Object self,
            Method method,
            Object[] arguments
    ) throws Exception;

    public abstract void constructorDone(
            Object self,
            Object[] arguments
    );

    public abstract Object handle(
            Object self,
            Method method,
            Object[] arguments,
            Callable<Object> originalMethod
    ) throws Exception;

    public abstract boolean isMock(Object instance);
}
