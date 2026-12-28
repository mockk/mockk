package io.mockk.junit5

import io.mockk.every
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.verify
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.discovery.DiscoverySelectors.selectMethod
import org.junit.platform.testkit.engine.EngineTestKit
import kotlin.reflect.KClass
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * [MockKExtension.ConfirmVerification] and [MockKExtension.CheckUnnecessaryStub] check object, static and
 * constructor mocks too, before the extension unmocks them.
 *
 * The fixtures are `@Disabled` for the normal test run and only run through [EngineTestKit].
 */
class MockKExtensionObjectStaticConstructorMocksTest {
    @Test
    fun confirmVerificationFailsForAnUnverifiedCall() {
        for (test in listOf("objectUnverified", "staticUnverified", "constructorUnverified")) {
            assertContains(
                failureOf(ConfirmVerificationFixture::class, test).orEmpty(),
                "Verification acknowledgment failed",
                message = test,
            )
        }
    }

    @Test
    fun confirmVerificationPassesForVerifiedCalls() {
        for (test in listOf("objectVerified", "staticVerified", "constructorVerified")) {
            assertEquals(null, failureOf(ConfirmVerificationFixture::class, test), test)
        }
    }

    @Test
    fun checkUnnecessaryStubFailsForAnUnusedStub() {
        for (test in listOf("objectStub", "staticStub", "constructorStub")) {
            assertContains(failureOf(CheckUnnecessaryStubFixture::class, test).orEmpty(), "Unnecessary stubbings detected", message = test)
        }
    }

    @Test
    fun mocksAreRemovedAfterAFailedCheck() {
        failureOf(CheckUnnecessaryStubFixture::class, "objectStub")
        failureOf(CheckUnnecessaryStubFixture::class, "staticStub")
        failureOf(CheckUnnecessaryStubFixture::class, "constructorStub")

        assertEquals("real", ObjectTarget.call())
        assertEquals("real", staticTarget())
        assertEquals("real", ConstructorTarget().call())
    }

    private fun failureOf(
        fixture: KClass<*>,
        test: String,
    ): String? {
        val finished =
            EngineTestKit
                .engine("junit-jupiter")
                .configurationParameter("junit.jupiter.conditions.deactivate", "org.junit.*DisabledCondition")
                .selectors(selectMethod(fixture.java, test))
                .execute()
                .testEvents()
                .finished()
                .list()
        val result = finished.single().getRequiredPayload(TestExecutionResult::class.java)
        return result.throwable.map { it.message }.orElse(null)
    }

    @Disabled("run by the tests above")
    @MockKExtension.ConfirmVerification
    @ExtendWith(MockKExtension::class)
    class ConfirmVerificationFixture {
        @Test
        fun objectUnverified() {
            mockkObject(ObjectTarget)
            ObjectTarget.call()
        }

        @Test
        fun objectVerified() {
            mockkObject(ObjectTarget)
            ObjectTarget.call()
            verify { ObjectTarget.call() }
        }

        @Test
        fun staticUnverified() {
            mockkStatic(::staticTarget)
            staticTarget()
        }

        @Test
        fun staticVerified() {
            mockkStatic(::staticTarget)
            staticTarget()
            verify { staticTarget() }
        }

        @Test
        fun constructorUnverified() {
            mockkConstructor(ConstructorTarget::class)
            ConstructorTarget().call()
        }

        @Test
        fun constructorVerified() {
            mockkConstructor(ConstructorTarget::class)
            constructed = ConstructorTarget().also { it.call() }
            verify { anyConstructed<ConstructorTarget>().call() }
        }
    }

    @Disabled("run by the tests above")
    @MockKExtension.CheckUnnecessaryStub
    @ExtendWith(MockKExtension::class)
    class CheckUnnecessaryStubFixture {
        @Test
        fun objectStub() {
            mockkObject(ObjectTarget)
            every { ObjectTarget.call() } returns "stubbed"
        }

        @Test
        fun staticStub() {
            mockkStatic(::staticTarget)
            every { staticTarget() } returns "stubbed"
        }

        @Test
        fun constructorStub() {
            mockkConstructor(ConstructorTarget::class)
            every { anyConstructed<ConstructorTarget>().call() } returns "stubbed"
        }
    }

    object ObjectTarget {
        fun call() = "real"
    }

    class ConstructorTarget {
        fun call() = "real"
    }

    private companion object {
        // Keeps the instance alive until the check has run
        var constructed: ConstructorTarget? = null
    }
}

private fun staticTarget() = "real"
