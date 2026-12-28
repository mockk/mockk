package io.mockk.impl.recording

import io.mockk.InternalPlatformDsl.toStr
import io.mockk.Matcher
import kotlin.reflect.KClass

internal class ConstructorCallPlaceholder(
    val mock: Any,
    val cls: KClass<*>,
    val matchers: List<Matcher<*>>,
) {
    override fun toString() = "constructedWith<${cls.toStr()}>(${matchers.joinToString(", ")})"
}
