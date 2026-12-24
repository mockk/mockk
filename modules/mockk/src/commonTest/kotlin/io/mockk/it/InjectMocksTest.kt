package io.mockk.it

import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.InjectMockKs
import io.mockk.impl.annotations.MockK
import io.mockk.verify
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * See issue #47
 */
class InjectMocksTest {
    interface IFoo

    class Foo : IFoo {
        fun method() {
        }
    }

    abstract class AbstractBar<T : IFoo> {
        lateinit var foo: T
    }

    class Bar : AbstractBar<Foo>() {
        fun call() {
            foo.method()
        }
    }

    @MockK
    lateinit var foo: Foo

    @InjectMockKs
    lateinit var bar: Bar

    @BeforeTest
    fun setUp() = MockKAnnotations.init(this)

    @Test
    fun test() {
        every { foo.method() } answers { nothing }

        bar.call()

        verify { foo.method() }
    }
}

/**
 * A property that has no value yet must not hide another property of a matching type
 */
class InjectMocksSkipUnsetPropertyTest {
    interface Repository

    class CachedRepository(
        val delegate: Repository,
    ) : Repository

    class Service {
        lateinit var source: Repository
    }

    class DecoratorTarget {
        @MockK
        lateinit var repository: Repository

        @InjectMockKs
        lateinit var cachedRepository: CachedRepository
    }

    class NullPropertyTarget {
        var backup: Repository? = null

        @MockK
        lateinit var repository: Repository

        @InjectMockKs
        lateinit var service: Service
    }

    @Test
    fun decoratorReceivesTheMockAndNotItself() {
        val target = DecoratorTarget()

        MockKAnnotations.init(target)

        kotlin.test.assertSame(target.repository, target.cachedRepository.delegate)
    }

    @Test
    fun nullPropertyIsSkipped() {
        val target = NullPropertyTarget()

        MockKAnnotations.init(target)

        kotlin.test.assertSame(target.repository, target.service.source)
    }
}

/**
 * See issue #1356
 * Test for injecting mocks as a List
 */
class InjectMocksListTest {
    interface IFoo {
        fun method()
    }

    class Foo1 : IFoo {
        override fun method() {}
    }

    class Foo2 : IFoo {
        override fun method() {}
    }

    class Bar(
        val foos: List<IFoo>,
    )

    @MockK
    lateinit var foo1: Foo1

    @MockK
    lateinit var foo2: Foo2

    @InjectMockKs
    lateinit var bar: Bar

    @BeforeTest
    fun setUp() = MockKAnnotations.init(this)

    @Test
    fun testListInjection() {
        kotlin.test.assertEquals(2, bar.foos.size)
        kotlin.test.assertTrue(bar.foos.contains(foo1))
        kotlin.test.assertTrue(bar.foos.contains(foo2))
    }
}

/**
 * See issue #1496, #1523, #1524
 * Test for @InjectMockKs dependency order resolution using topological sort.
 *
 * Problem: MockK previously processed @InjectMockKs fields in reflection order,
 * which failed when dependency order differed from field declaration order.
 *
 * Solution: Use dependency order (via MockKAnnotations.init(useDependencyOrder = true))
 * to resolve dependencies in correct order.
 */
class InjectMocksDependencyOrderTest {
    // ========== Domain Classes ==========

    interface Repository {
        fun getData(): String
    }

    // Two-level: A depends on B
    class ServiceB(
        val repository: Repository,
    )

    class ServiceA(
        val b: ServiceB,
    )

    // Three-level chain: A -> B -> C (reverse alphabetical)
    class LevelC(
        val repository: Repository,
    )

    class LevelB(
        val c: LevelC,
    )

    class LevelA(
        val b: LevelB,
    )

    // Diamond dependency: D -> (B, C), B -> A, C -> A
    class DiamondA(
        val repository: Repository,
    )

    class DiamondB(
        val a: DiamondA,
    )

    class DiamondC(
        val a: DiamondA,
    )

    class DiamondD(
        val b: DiamondB,
        val c: DiamondC,
    )

    interface InterfaceDependency

    class InterfaceDependencyImpl : InterfaceDependency

    class InterfaceConsumer(
        val dependency: InterfaceDependency,
    )

    class ListInterfaceConsumer(
        val dependencies: List<InterfaceDependency>,
    )

    // Decorator: implements the interface it receives in its constructor
    class CachingRepository(
        val delegate: Repository,
    ) : Repository {
        override fun getData(): String = delegate.getData()
    }

    // Composite: implements the interface it receives a list of
    class CompositeRepository(
        val delegates: List<Repository>,
    ) : Repository {
        override fun getData(): String = delegates.joinToString { it.getData() }
    }

    class RepositoryConsumer(
        val repository: Repository,
    )

    // Circular dependency (intentionally no "Circular" in class name for test accuracy)
    class NodeX(
        val y: NodeY,
    )

    class NodeY(
        val x: NodeX,
    )

    // ========== Test 1: Two-level dependency ==========

    class TwoLevelTestTarget {
        @MockK
        lateinit var repository: Repository

        @InjectMockKs
        lateinit var a: ServiceA // Depends on B

        @InjectMockKs
        lateinit var b: ServiceB
    }

    @Test
    fun twoLevelDependencyWithoutTopologicalSort() {
        val obj = TwoLevelTestTarget()

        val exception =
            kotlin.test.assertFailsWith<io.mockk.MockKException> {
                MockKAnnotations.init(obj)
            }

        kotlin.test.assertTrue(
            exception.message?.contains("No matching constructors found") == true,
            "Error should mention 'No matching constructors found', but was: ${exception.message}",
        )
    }

    @Test
    fun twoLevelDependency() {
        val obj = TwoLevelTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertNotNull(obj.b, "ServiceB should be created")
        kotlin.test.assertNotNull(obj.a, "ServiceA should be created")
        kotlin.test.assertSame(obj.b, obj.a.b, "ServiceA.b should be the injected ServiceB")
    }

    // ========== Test 2: Three-level chain ==========

    class ThreeLevelTestTarget {
        @MockK
        lateinit var repository: Repository

        @InjectMockKs
        lateinit var a: LevelA // Depends on B

        @InjectMockKs
        lateinit var b: LevelB // Depends on C

        @InjectMockKs
        lateinit var c: LevelC // Independent (only needs @MockK)
    }

    @Test
    fun threeLevelChainDependencyWithoutTopologicalSort() {
        val obj = ThreeLevelTestTarget()

        val exception =
            kotlin.test.assertFailsWith<io.mockk.MockKException> {
                MockKAnnotations.init(obj)
            }

        kotlin.test.assertTrue(
            exception.message?.contains("No matching constructors found") == true,
            "Error should mention 'No matching constructors found', but was: ${exception.message}",
        )
    }

    @Test
    fun threeLevelChainDependency() {
        val obj = ThreeLevelTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertNotNull(obj.c, "LevelC should be created")
        kotlin.test.assertNotNull(obj.b, "LevelB should be created")
        kotlin.test.assertNotNull(obj.a, "LevelA should be created")
        kotlin.test.assertSame(obj.c, obj.b.c, "LevelB.c should be the injected LevelC")
        kotlin.test.assertSame(obj.b, obj.a.b, "LevelA.b should be the injected LevelB")
    }

    // ========== Test 3: Diamond dependency ==========

    class DiamondTestTarget {
        @MockK
        lateinit var repository: Repository

        @InjectMockKs
        lateinit var alpha: DiamondD // 'alpha' is first, but needs beta & gamma

        @InjectMockKs
        lateinit var beta: DiamondB // Needs zeta

        @InjectMockKs
        lateinit var gamma: DiamondC // Needs zeta

        @InjectMockKs
        lateinit var zeta: DiamondA // 'zeta' is last, but is independent (leaf)
    }

    @Test
    fun diamondDependencyWithoutTopologicalSort() {
        val obj = DiamondTestTarget()

        val exception =
            kotlin.test.assertFailsWith<io.mockk.MockKException> {
                MockKAnnotations.init(obj)
            }

        kotlin.test.assertTrue(
            exception.message?.contains("No matching constructors found") == true,
            "Error should mention 'No matching constructors found', but was: ${exception.message}",
        )
    }

    @Test
    fun diamondDependency() {
        val obj = DiamondTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertNotNull(obj.zeta, "DiamondA (zeta) should be created")
        kotlin.test.assertNotNull(obj.beta, "DiamondB (beta) should be created")
        kotlin.test.assertNotNull(obj.gamma, "DiamondC (gamma) should be created")
        kotlin.test.assertNotNull(obj.alpha, "DiamondD (alpha) should be created")

        kotlin.test.assertSame(obj.zeta, obj.beta.a, "DiamondB.a should be zeta")
        kotlin.test.assertSame(obj.zeta, obj.gamma.a, "DiamondC.a should be zeta")
        kotlin.test.assertSame(obj.beta, obj.alpha.b, "DiamondD.b should be beta")
        kotlin.test.assertSame(obj.gamma, obj.alpha.c, "DiamondD.c should be gamma")
    }

    // ========== Test 4: Interface dependency ==========

    class InterfaceDependencyTestTarget {
        @InjectMockKs
        lateinit var consumer: InterfaceConsumer

        @InjectMockKs
        lateinit var implementation: InterfaceDependencyImpl
    }

    @Test
    fun interfaceDependency() {
        val obj = InterfaceDependencyTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertNotNull(obj.implementation, "InterfaceDependencyImpl should be created")
        kotlin.test.assertNotNull(obj.consumer, "InterfaceConsumer should be created")
        kotlin.test.assertSame(obj.implementation, obj.consumer.dependency, "InterfaceConsumer should receive the implementation")
    }

    // ========== Test 5: List dependency ==========

    class ListDependencyTestTarget {
        @InjectMockKs
        lateinit var consumer: ListInterfaceConsumer

        @InjectMockKs
        lateinit var implementation1: InterfaceDependencyImpl

        @InjectMockKs
        lateinit var implementation2: InterfaceDependencyImpl
    }

    @Test
    fun listDependency() {
        val obj = ListDependencyTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertNotNull(obj.implementation1, "The first InterfaceDependencyImpl should be created")
        kotlin.test.assertNotNull(obj.implementation2, "The second InterfaceDependencyImpl should be created")
        kotlin.test.assertNotNull(obj.consumer, "ListInterfaceConsumer should be created")
        kotlin.test.assertEquals(2, obj.consumer.dependencies.size, "ListInterfaceConsumer should receive two implementations")
        kotlin.test.assertTrue(
            obj.consumer.dependencies.contains(obj.implementation1),
            "ListInterfaceConsumer should receive the first implementation",
        )
        kotlin.test.assertTrue(
            obj.consumer.dependencies.contains(obj.implementation2),
            "ListInterfaceConsumer should receive the second implementation",
        )
    }

    // ========== Test 6: Decorator of its own constructor parameter type ==========

    class DecoratorTestTarget {
        @MockK
        lateinit var delegate: Repository

        @InjectMockKs
        lateinit var consumer: RepositoryConsumer

        @InjectMockKs
        lateinit var cachingRepository: CachingRepository
    }

    @Test
    fun decoratorIsNotItsOwnDependency() {
        val obj = DecoratorTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertSame(obj.delegate, obj.cachingRepository.delegate, "CachingRepository should wrap the mock")
        kotlin.test.assertSame(obj.cachingRepository, obj.consumer.repository, "RepositoryConsumer should receive the decorator")
    }

    class CompositeTestTarget {
        @MockK
        lateinit var delegate: Repository

        @InjectMockKs
        lateinit var consumer: RepositoryConsumer

        @InjectMockKs
        lateinit var compositeRepository: CompositeRepository
    }

    @Test
    fun compositeIsNotItsOwnDependency() {
        val obj = CompositeTestTarget()
        MockKAnnotations.init(obj, useDependencyOrder = true)

        kotlin.test.assertTrue(obj.delegate in obj.compositeRepository.delegates, "CompositeRepository should receive the mock")
        kotlin.test.assertNotNull(obj.consumer, "RepositoryConsumer should be created")
    }

    // ========== Test 7: Circular dependency detection ==========

    class CircularTestTarget {
        @InjectMockKs
        lateinit var x: NodeX

        @InjectMockKs
        lateinit var y: NodeY
    }

    @Test
    fun circularDependencyWithoutTopologicalSort() {
        val obj = CircularTestTarget()

        val exception =
            kotlin.test.assertFailsWith<io.mockk.MockKException> {
                MockKAnnotations.init(obj)
            }

        kotlin.test.assertTrue(
            exception.message?.contains("No matching constructors found") == true,
            "Error should mention 'No matching constructors found', but was: ${exception.message}",
        )
    }

    @Test
    fun circularDependencyDetection() {
        val obj = CircularTestTarget()

        val exception =
            kotlin.test.assertFailsWith<io.mockk.MockKException> {
                MockKAnnotations.init(obj, useDependencyOrder = true)
            }

        kotlin.test.assertTrue(
            exception.message?.contains("Circular") == true,
            "Error should mention 'Circular', but was: ${exception.message}",
        )
    }
}
