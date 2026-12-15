package io.mockk.proxy.jvm.advice.jvm;

import io.mockk.proxy.jvm.advice.BaseAdvice;
import io.mockk.proxy.jvm.advice.ProxyAdviceId;
import io.mockk.proxy.jvm.dispatcher.JvmMockKDispatcher;
import io.mockk.proxy.jvm.advice.OriginMethodResolver;
import io.mockk.proxy.jvm.advice.SubclassProxyBridgeResolver;
import io.mockk.proxy.jvm.util.DefaultInterfaceMethodResolver;
import net.bytebuddy.implementation.bind.annotation.*;

import java.lang.reflect.Method;
import java.util.concurrent.Callable;

public class JvmMockKProxyInterceptor extends BaseAdvice {
    public JvmMockKProxyInterceptor(MockHandlerMap handlers) {
        super(handlers);
    }

    @RuntimeType
    @BindingPriority(BindingPriority.DEFAULT * 2)
    public static Object intercept(@ProxyAdviceId long id,
                                   @This Object self,
                                   @Origin Method method,
                                   @Origin String origin,
                                   @AllArguments Object[] args,
                                   @SuperCall final Callable<Object> originalMethod) throws Throwable {
        JvmMockKDispatcher dispatcher = get(id, self);

        if (dispatcher == null) {
            return originalMethod.call();
        }

        return dispatcher.handle(self, resolve(self, method, origin, args), args, originalMethod);
    }

    @RuntimeType
    public static Object interceptNoSuper(@ProxyAdviceId long id,
                                          @This Object self,
                                          @Origin Method method,
                                          @Origin String origin,
                                          @AllArguments Object[] args) throws Throwable {
        JvmMockKDispatcher dispatcher = get(id, self);

        if (dispatcher == null) {
            return null;
        }

        Method trueMethod = resolve(self, method, origin, args);
        return dispatcher.handle(self, trueMethod, args, DefaultInterfaceMethodResolver.Companion.getDefaultImplementationOrNull$mockk_agent(self, trueMethod, args));

    }

    /**
     * The method a proxy call is recorded against. Byte Buddy's {@code @Origin Method} is
     * corrected when it was cross-wired to the wrong return-type overload, and a supertype
     * signature of a covariant override is then recorded as the override itself.
     */
    private static Method resolve(Object self, Method method, String origin, Object[] args) {
        Method trueMethod = OriginMethodResolver.INSTANCE.resolve(method, origin);
        return SubclassProxyBridgeResolver.INSTANCE.resolve(self, trueMethod, args);
    }

}