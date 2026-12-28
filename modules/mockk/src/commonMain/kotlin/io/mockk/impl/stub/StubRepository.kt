package io.mockk.impl.stub

import io.mockk.MockKException
import io.mockk.impl.InternalPlatform
import io.mockk.impl.MultiNotifier.Session
import io.mockk.impl.WeakRef
import io.mockk.impl.log.SafeToString
import kotlin.reflect.KClass

class StubRepository(
    val safeToString: SafeToString,
) {
    private val stubs = InternalPlatform.weakMap<Any, WeakRef>()
    private val recordCallMultiNotifier = InternalPlatform.multiNotifier()

    fun stubFor(mock: Any): Stub =
        get(mock)
            ?: throw MockKException(safeToString.exec { "can't find stub $mock" })

    fun add(
        mock: Any,
        stub: Stub,
    ) {
        stubs[mock] = InternalPlatform.weakRef(stub)
    }

    fun remove(mock: Any) = stubs.remove(mock)?.value as? Stub

    operator fun get(mock: Any): Stub? = stubs[mock]?.value as? Stub

    val allStubs: List<Stub>
        get() = stubs.values.mapNotNull { it.value as? Stub }

    internal fun clear(
        currentThreadOnly: Boolean,
        excludeMocks: List<Any>,
    ) {
        val excludePlatformMockKeys = InternalPlatform.getMockKeys(excludeMocks)
        val currentThreadId = Thread.currentThread().id

        // Recursively collect all children keys
        val excludeMockKeys = mutableSetOf<Any>()
        excludeMockKeys.addAll(excludePlatformMockKeys)
        val queue = ArrayDeque(excludePlatformMockKeys)
        while (queue.isNotEmpty()) {
            val parentKey = queue.removeFirst()
            val childrenKeys =
                (stubs[parentKey]?.value as? MockKStub)?.getChildrenKeys() ?: emptyList()
            for (childKey in childrenKeys) {
                if (excludeMockKeys.add(childKey)) {
                    queue.add(childKey)
                }
            }
        }

        val removedStubs = mutableListOf<Stub>()
        stubs.removeIf { key, stub ->
            val remove = key !in excludeMockKeys && (!currentThreadOnly || (stub.value as? Stub)?.threadId == currentThreadId)
            if (remove) (stub.value as? Stub)?.let { removedStubs.add(it) }
            remove
        }
        // the agent keeps its own mock -> handler map, dispose so the mocks can actually be collected
        removedStubs.forEach { it.dispose() }
    }

    fun notifyCallRecorded(stub: MockKStub) {
        recordCallMultiNotifier.notify(stub)
    }

    internal fun notifyConstructorCalled(cls: KClass<*>) {
        recordCallMultiNotifier.notify(cls.java)
    }

    fun openRecordCallAwaitSession(
        stubs: List<Stub>,
        timeout: Long,
    ): Session = openRecordCallAwaitSession(stubs, timeout, emptyList())

    internal fun openRecordCallAwaitSession(
        stubs: List<Stub>,
        timeout: Long,
        constructedTypes: List<KClass<*>>,
    ): Session = recordCallMultiNotifier.openSession(stubs + constructedTypes.map { it.java }, timeout)
}
