package io.mockk.proxy;

import io.mockk.proxy.jvm.JvmMockKAgentFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.security.ProtectionDomain;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;

import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.jar.asm.ClassReader;
import net.bytebuddy.jar.asm.ClassVisitor;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.Opcodes;

import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("unchecked")
public class JvmMockKProxyMakerTest {
    MockKProxyMaker maker;
    MockKStaticProxyMaker staticMaker;

    static boolean[] executed = new boolean[10];

    ListAppendingHandler handler;


    @BeforeEach
    public void setUp() {
        Arrays.fill(executed, false);
        handler = new ListAppendingHandler();

        JvmMockKAgentFactory agentFactory = new JvmMockKAgentFactory();

        agentFactory.init(MockKAgentLogFactory.Companion.getSimpleConsoleLogFactory());

        maker = agentFactory.getProxyMaker();
        staticMaker = agentFactory.getStaticProxyMaker();
    }

    static class A {
        public void a() {
            executed[0] = true;
        }
    }

    private <T> T makeProxy(Class<T> cls) {
        return maker.proxy(cls, new Class[0], handler, false, null).get();
    }

    private <T> Cancelable<T> makeCancelableProxy(Class<T> cls) {
        return maker.proxy(cls, new Class[0], handler, false, null);
    }

    @Test
    public void openClassProxy() {
        A proxy = makeProxy(A.class);

        proxy.a();

        Assertions.assertFalse(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void openClassCallOriginalProxy() {
        handler.callOriginal = true;
        A proxy = makeProxy(A.class);

        proxy.a();

        assertTrue(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void garbageCollectedProxy() {
        handler.callOriginal = true;
        Cancelable<A> cancelableProxy = makeCancelableProxy(A.class);

        // Make sure that calling GC before `.get` does not cause an exception
        System.gc();

        A proxy = cancelableProxy.get();
        proxy.a();

        assertTrue(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");

    }

    static final class B {
        public void a() {
            executed[0] = true;
        }
    }

    private static byte[] readClassFile(ClassLoader loader, String binaryName) throws IOException {
        try (InputStream stream = loader.getResourceAsStream(binaryName.replace('.', '/') + ".class")) {
            return stream.readAllBytes();
        }
    }

    private static byte[] stripFinalFlag(byte[] classFile) {
        ClassReader reader = new ClassReader(classFile);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                super.visit(version, access & ~Opcodes.ACC_FINAL, name, signature, superName, interfaces);
            }
        }, 0);
        return writer.toByteArray();
    }

    private static ClassLoader defineFinalNestedFixtureWithStrippedFinalFlag(ClassLoader appLoader) throws IOException {
        byte[] holderClassFile = readClassFile(appLoader, "io.mockk.proxy.FinalClassFixture");
        byte[] strippedNestedClassFile = stripFinalFlag(readClassFile(appLoader, "io.mockk.proxy.FinalClassFixture$Nested"));
        return new ClassLoader(appLoader) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals("io.mockk.proxy.FinalClassFixture") || name.equals("io.mockk.proxy.FinalClassFixture$Nested")) {
                    synchronized (getClassLoadingLock(name)) {
                        Class<?> cls = findLoadedClass(name);
                        if (cls == null) {
                            byte[] bytes = name.equals("io.mockk.proxy.FinalClassFixture$Nested") ? strippedNestedClassFile : holderClassFile;
                            cls = defineClass(name, bytes, 0, bytes.length);
                        }
                        if (resolve) {
                            resolveClass(cls);
                        }
                        return cls;
                    }
                }
                return super.loadClass(name, resolve);
            }
        };
    }

    @Test
    public void deFinalizedNestedClassProxy() throws Exception {
        ClassLoader fixtureLoader = defineFinalNestedFixtureWithStrippedFinalFlag(JvmMockKProxyMakerTest.class.getClassLoader());
        Class<?> definalizedClass = fixtureLoader.loadClass("io.mockk.proxy.FinalClassFixture$Nested");
        Class<?> fixtureClass = fixtureLoader.loadClass("io.mockk.proxy.FinalClassFixture");

        Runnable proxy = (Runnable) maker.proxy(definalizedClass, new Class[0], handler, false, null).get();

        proxy.run();

        assertEquals(0, fixtureClass.getDeclaredField("nestedRunCalls").getInt(null));
        checkProxyHandlerCalled(1, proxy, "run");
    }

    @Test
    public void finalClassProxy() {
        B proxy = makeProxy(B.class);

        proxy.a();

        assertFalse(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void finalClassCallOriginalProxy() {
        handler.callOriginal = true;
        B proxy = makeProxy(B.class);

        proxy.a();

        assertTrue(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    interface C {
        void a();
    }

    @Test
    public void interfaceProxy() {
        C proxy = makeProxy(C.class);

        proxy.a();

        assertFalse(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    static abstract class D {
        abstract void a();
    }

    @Test
    public void abstractClassProxy() {
        D proxy = makeProxy(D.class);

        proxy.a();

        assertFalse(executed[0]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    static class E1 extends A {
        public void a() {
            executed[1] = true;
            super.a();
        }
    }

    @Test
    public void openSubClassProxy1() {
        E1 proxy = makeProxy(E1.class);

        proxy.a();

        assertFalse(executed[0]);
        assertFalse(executed[1]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void openSubClassCallOriginalProxy1() {
        handler.callOriginal = true;
        E1 proxy = makeProxy(E1.class);

        proxy.a();

        assertTrue(executed[0]);
        assertTrue(executed[1]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    static class E2 extends A {
        public void a() {
            executed[1] = true;
        }
    }

    @Test
    public void openSubClassProxy2() {
        E2 proxy = makeProxy(E2.class);

        proxy.a();

        assertFalse(executed[0]);
        assertFalse(executed[1]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void openSubClassCallOriginalProxy2() {
        handler.callOriginal = true;
        E2 proxy = makeProxy(E2.class);

        proxy.a();

        assertFalse(executed[0]);
        assertTrue(executed[1]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    static class E3 extends A {
        public void a() {
            executed[1] = true;
            b();
        }

        public void b() {
            executed[2] = true;
        }
    }

    @Test
    public void openSubClassProxy3() {
        E3 proxy = makeProxy(E3.class);

        proxy.a();

        assertFalse(executed[0]);
        assertFalse(executed[1]);
        assertFalse(executed[2]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void openSubClassCallOriginalProxy3() {
        handler.callOriginal = true;
        E3 proxy = makeProxy(E3.class);

        proxy.a();

        assertFalse(executed[0]);
        assertTrue(executed[1]);
        assertTrue(executed[2]);
        checkProxyHandlerCalled(2, proxy, "a");
    }

    static class F extends A {
        public void a() {
            executed[1] = true;
            b();
        }

        public void b() {
            executed[2] = true;
        }
    }

    static class G extends F {
        public void a() {
            executed[3] = true;
            super.a();
        }

        public void b() {
            executed[4] = true;
            super.b();
        }
    }

    @Test
    public void openComplexSubClassProxy() {
        G proxy = makeProxy(G.class);

        proxy.a();

        assertFalse(executed[0]);
        assertFalse(executed[1]);
        assertFalse(executed[2]);
        assertFalse(executed[3]);
        assertFalse(executed[4]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void openComplexSubClassCallOriginalProxy() {
        handler.callOriginal = true;
        G proxy = makeProxy(G.class);

        proxy.a();

        assertFalse(executed[0]);
        assertTrue(executed[1]);
        assertTrue(executed[2]);
        assertTrue(executed[3]);
        assertTrue(executed[4]);
        checkProxyHandlerCalled(2, proxy, "a");
    }

    static abstract class F1 extends A {
        public void a() {
            executed[1] = true;
            b();
        }

        public void b() {
            executed[2] = true;
        }
    }

    static final class G1 extends F1 {
        public void a() {
            executed[3] = true;
            super.a();
        }

        public void b() {
            executed[4] = true;
            super.b();
        }
    }

    @Test
    public void finalComplexSubClassProxy() {
        G1 proxy = makeProxy(G1.class);

        proxy.a();

        assertFalse(executed[0]);
        assertFalse(executed[1]);
        assertFalse(executed[2]);
        assertFalse(executed[3]);
        assertFalse(executed[4]);
        checkProxyHandlerCalled(1, proxy, "a");
    }

    @Test
    public void finalComplexSubClassCallOriginalProxy() {
        handler.callOriginal = true;
        G1 proxy = makeProxy(G1.class);

        proxy.a();

        assertFalse(executed[0]);
        assertTrue(executed[1]);
        assertTrue(executed[2]);
        assertTrue(executed[3]);
        assertTrue(executed[4]);
        checkProxyHandlerCalled(2, proxy, "a");
    }

    static class H {
        static void a() {
            executed[0] = true;
        }
    }

    @Test
    public void staticProxy() {
        staticMaker.staticProxy(H.class, handler);

        H.a();

        assertFalse(executed[0]);
        checkProxyHandlerCalled(1, H.class, "a");
    }

    @Test
    public void staticCallOriginalProxy() {
        handler.callOriginal = true;
        staticMaker.staticProxy(H.class, handler);

        H.a();

        assertTrue(executed[0]);
        checkProxyHandlerCalled(1, H.class, "a");
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE})
    @interface ClassAnnotation {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.METHOD})
    @interface MethodAnnotation {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.PARAMETER})
    @interface ParameterAnnotation {
    }

    @ClassAnnotation
    static class I {
        @MethodAnnotation
        public void i(@ParameterAnnotation String parameter) {
            executed[0] = true;
        }
    }

    @Test
    public void openClassAnnotationProxy() throws Exception {
        I proxy = makeProxy(I.class);

        Class proxyClass = proxy.getClass();
        assertTrue(proxyClass.isAnnotationPresent(ClassAnnotation.class));
        @SuppressWarnings("unchecked")
        Method proxyMethod = proxyClass.getMethod("i", String.class);
        assertTrue(proxyMethod.isAnnotationPresent(MethodAnnotation.class));
        assertEquals(ParameterAnnotation.class, proxyMethod.getParameterAnnotations()[0][0].annotationType());

        proxy.i("");

        assertFalse(executed[0]);
        checkProxyHandlerCalled(1, proxy, "i", 1, 1);
    }

    interface DefaultParent {
        default void inherited() {
            executed[0] = true;
        }
    }

    interface AbstractChild extends DefaultParent {
        void abstractMethod();
    }

    @Test
    public void onlyRetransformsInterfacesDeclaringDefaultMethods() {
        Instrumentation instrumentation = ByteBuddyAgent.getInstrumentation();
        List<Class<?>> transformed = new ArrayList<>();
        ClassFileTransformer observer = new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                    ProtectionDomain domain, byte[] bytes) {
                if (type != null && (type == DefaultParent.class || type == AbstractChild.class)) {
                    transformed.add(type);
                }
                return null;
            }
        };

        instrumentation.addTransformer(observer, true);
        try {
            Cancelable<AbstractChild> mock = makeCancelableProxy(AbstractChild.class);
            try {
                AbstractChild proxy = mock.get();
                proxy.inherited();
                proxy.abstractMethod();
                assertFalse(executed[0]);
                assertEquals(2, handler.calls.size());
                assertTrue(transformed.contains(DefaultParent.class));
                assertFalse(transformed.contains(AbstractChild.class));
            } finally {
                mock.cancel();
            }
        } finally {
            instrumentation.removeTransformer(observer);
        }
    }

    interface InterfaceWithDefault {
        default void foo(Runnable d) {
            d.run();
        }
    }

    static public class ClassImplementingPackagePrivateInterfaceWithDefaultMethod implements InterfaceWithDefault {
    }

    @Test
    public void classImplementingPackagePrivateInterfaceWithDefaultMethodProxy() {
        ClassImplementingPackagePrivateInterfaceWithDefaultMethod proxy = makeProxy(ClassImplementingPackagePrivateInterfaceWithDefaultMethod.class);

        proxy.foo(() -> { executed[0] = true; });

        assertFalse(executed[0]);
        checkProxyHandlerCalled(1, proxy, "foo", 1, 1);
    }

    private void checkProxyHandlerCalled(int nTimes, Object proxy, String methodName) {
        checkProxyHandlerCalled(nTimes, proxy, methodName, 0, 0);
    }

    private void checkProxyHandlerCalled(int nTimes, Object proxy, String methodName, int parameterType, int argsLength) {

        StringBuilder sb = new StringBuilder();
        for (Call call : handler.calls) {
            sb.append(call.method);
            sb.append('\n');
        }

        assertEquals(
                nTimes,
                handler.calls.size(),
                "Amount of calls differ. Calls:\n" + sb
        );
        Call call = handler.calls.get(0);
        assertSame(proxy, call.self);
        assertSame(methodName, call.method.getName());
        assertSame(parameterType, call.method.getParameterTypes().length);
        assertSame(argsLength, call.args.length);
    }

    private static class ListAppendingHandler implements MockKInvocationHandler {
        boolean callOriginal = false;

        Object returnValue = null;

        List<Call> calls = new ArrayList<>();

        @Override
        public Object invocation(Object self,
                                 Method method,
                                 Callable<?> originalCall,
                                 Object[] args) throws Exception {

            calls.add(new Call(self, method, args));
            if (callOriginal) {
                return originalCall.call();
            } else {
                return returnValue;
            }
        }
    }

    private static class Call {
        StackTraceElement[] stackTrace;
        Object self;
        Method method;
        Object[] args;

        public Call(Object self, Method method, Object[] args) {
            this.self = self;
            this.method = method;
            this.args = args;
            this.stackTrace = new Exception().getStackTrace();
        }

        @Override
        public String toString() {
            return "Call{method clazz=" + Arrays.toString(this.stackTrace) + '}';
        }
    }
}
