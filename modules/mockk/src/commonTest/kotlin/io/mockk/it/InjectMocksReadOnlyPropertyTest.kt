package io.mockk.it

import io.mockk.MockKAnnotations
import io.mockk.impl.annotations.InjectMockKs
import io.mockk.impl.annotations.MockK
import io.mockk.impl.annotations.OverrideMockKs
import kotlin.test.Test
import kotlin.test.assertSame

/**
 * Mocks are injected into the instance a read-only property already holds, as they are for a `var`.
 */
class InjectMocksReadOnlyPropertyTest {
    class Engine

    class Car {
        lateinit var engine: Engine
    }

    class NamedCar(
        val name: String,
    ) {
        lateinit var engine: Engine
    }

    class AssembledCar {
        val engine = Engine()
    }

    class InjectTarget {
        @MockK
        lateinit var engine: Engine

        @InjectMockKs
        val car = Car()
    }

    class UnmatchedConstructorTarget {
        @MockK
        lateinit var engine: Engine

        @InjectMockKs
        val car = NamedCar("Beetle")
    }

    class OverrideTarget {
        @MockK
        lateinit var engine: Engine

        @OverrideMockKs
        val car = AssembledCar()
    }

    @Test
    fun injectMockKsFillsInstanceHeldByVal() {
        val target = InjectTarget()
        MockKAnnotations.init(target)

        assertSame(target.engine, target.car.engine)
    }

    @Test
    fun injectMockKsDoesNotNeedConstructorForInstanceHeldByVal() {
        val target = UnmatchedConstructorTarget()
        MockKAnnotations.init(target)

        assertSame(target.engine, target.car.engine)
    }

    @Test
    fun overrideMockKsReplacesValuesOfInstanceHeldByVal() {
        val target = OverrideTarget()
        MockKAnnotations.init(target)

        assertSame(target.engine, target.car.engine)
    }
}
