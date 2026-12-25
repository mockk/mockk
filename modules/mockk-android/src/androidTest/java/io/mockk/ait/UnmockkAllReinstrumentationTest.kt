package io.mockk.ait

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.test.MinSdk
import io.mockk.test.MinSdkRule
import io.mockk.unmockkAll
import org.junit.Rule
import org.junit.runner.RunWith
import java.time.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

private object ReinstrumentationSource {
    fun day(): DayOfWeek = DayOfWeek.MONDAY
}

private fun reinstrumentationTopLevelDay(): DayOfWeek = DayOfWeek.MONDAY

/**
 * Mocking an object or a static function and calling `unmockkAll` in every test keeps working, also
 * once the classes that are no longer intercepted were reverted to their original bytecode. That
 * classes are not retransformed on every cycle is covered by `RetransformInlineInstrumentationTest`.
 */
@RunWith(AndroidJUnit4::class)
class UnmockkAllReinstrumentationTest {
    @Rule
    @JvmField
    val minSdkRule = MinSdkRule()

    @Test
    @MinSdk(Build.VERSION_CODES.P)
    fun objectMockCanBeStubbedAgainAfterEveryUnmockkAll() {
        repeat(CYCLES) {
            mockkObject(ReinstrumentationSource)
            every { ReinstrumentationSource.day() } returns DayOfWeek.TUESDAY
            assertEquals(DayOfWeek.TUESDAY, ReinstrumentationSource.day())

            unmockkAll()
            assertEquals(DayOfWeek.MONDAY, ReinstrumentationSource.day())
        }
    }

    @Test
    @MinSdk(Build.VERSION_CODES.P)
    fun staticMockCanBeStubbedAgainAfterEveryUnmockkAll() {
        repeat(CYCLES) {
            mockkStatic(::reinstrumentationTopLevelDay)
            every { reinstrumentationTopLevelDay() } returns DayOfWeek.TUESDAY
            assertEquals(DayOfWeek.TUESDAY, reinstrumentationTopLevelDay())

            unmockkAll()
            assertEquals(DayOfWeek.MONDAY, reinstrumentationTopLevelDay())
        }
    }

    @Test
    @MinSdk(Build.VERSION_CODES.P)
    fun mockingWorksAfterTheRetiredClassesWereRetransformedBack() {
        mockkObject(ReinstrumentationSource)
        every { ReinstrumentationSource.day() } returns DayOfWeek.TUESDAY
        unmockkAll()

        // Longer than the time a class that is no longer intercepted stays instrumented.
        Thread.sleep(IDLE_WAIT_MILLIS)

        assertEquals(DayOfWeek.MONDAY, ReinstrumentationSource.day())
        mockkObject(ReinstrumentationSource)
        every { ReinstrumentationSource.day() } returns DayOfWeek.FRIDAY
        assertEquals(DayOfWeek.FRIDAY, ReinstrumentationSource.day())
        unmockkAll()
    }

    private companion object {
        const val CYCLES = 20
        const val IDLE_WAIT_MILLIS = 3_000L
    }
}
