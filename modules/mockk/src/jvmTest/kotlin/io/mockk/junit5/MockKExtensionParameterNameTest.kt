package io.mockk.junit5

import io.mockk.impl.annotations.MockK
import io.mockk.impl.annotations.RelaxedMockK
import io.mockk.mockk
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import org.junit.jupiter.api.function.Executable
import java.lang.reflect.Parameter
import java.util.Optional
import kotlin.reflect.jvm.javaMethod
import kotlin.test.assertContains
import kotlin.test.assertFalse

class MockKExtensionParameterNameTest {
    @Test
    fun `mock uses the parameter name by default`() {
        assertContains(resolve(0), "executable#")
    }

    @Test
    fun `relaxed mock uses the parameter name by default`() {
        assertContains(resolve(1), "executable#")
    }

    @Test
    fun `explicit mock name takes precedence over the parameter name`() {
        val description = resolve(2)
        assertContains(description, "custom#")
        assertFalse(description.contains("executable"))
    }

    @Suppress("UNUSED_PARAMETER")
    private fun holder(
        @MockK mock: Any,
        @RelaxedMockK relaxed: Any,
        @MockK(name = "custom") named: Any,
    ) = Unit

    private fun resolve(index: Int): String {
        val context = NamedParameterContext(::holder.javaMethod!!.parameters[index])
        return MockKExtension().resolveParameter(context, mockk<ExtensionContext>(relaxed = true)).toString()
    }

    private class NamedParameterContext(
        private val annotated: Parameter,
    ) : ParameterContext {
        // Jupiter retains parameter names even when the test sources are compiled without -java-parameters.
        override fun getParameter(): Parameter =
            Assertions::class.java.getMethod("assertThrows", Class::class.java, Executable::class.java).parameters[1]

        override fun getIndex() = 1

        override fun getTarget(): Optional<Any> = Optional.empty()

        override fun isAnnotated(annotationType: Class<out Annotation>) = annotated.isAnnotationPresent(annotationType)

        override fun <A : Annotation> findAnnotation(annotationType: Class<A>): Optional<A> =
            Optional.ofNullable(annotated.getAnnotation(annotationType))

        override fun <A : Annotation> findRepeatableAnnotations(annotationType: Class<A>): List<A> =
            annotated.getAnnotationsByType(annotationType).toList()
    }
}
