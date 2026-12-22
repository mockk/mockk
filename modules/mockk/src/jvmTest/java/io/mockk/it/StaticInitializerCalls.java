package io.mockk.it;

/**
 * Classes with a static initializer that calls {@link Dependency}, which the tests mock.
 * A class is initialized only once per JVM, so every test needs a class of its own.
 */
public class StaticInitializerCalls {
    public static class Dependency {
        public static String name() {
            return "real";
        }
    }

    public static class StubbedWithMatcher {
        private static final String NAME = Dependency.name();

        public static String greet(int times) {
            return NAME + times;
        }

        public static String initializedWith() {
            return NAME;
        }
    }

    public static class StubbedWithValue {
        private static final String NAME = Dependency.name();

        public static String greet(int times) {
            return NAME + times;
        }

        public static String initializedWith() {
            return NAME;
        }
    }

    public static class StubbedInCoroutine {
        private static final String NAME = Dependency.name();

        public static String greet(int times) {
            return NAME + times;
        }

        public static String initializedWith() {
            return NAME;
        }
    }

    public static class Verified {
        private static final String NAME = Dependency.name();

        public static String greet(int times) {
            return NAME + times;
        }

        public static String initializedWith() {
            return NAME;
        }
    }

    public static class Returned {
        private static final String NAME = Dependency.name();

        public String greet(int times) {
            return NAME + times;
        }

        public static String initializedWith() {
            return NAME;
        }
    }

    public interface Factory {
        Returned create(int id);
    }
}
