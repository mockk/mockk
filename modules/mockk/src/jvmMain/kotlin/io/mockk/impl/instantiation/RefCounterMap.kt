package io.mockk.impl.instantiation

import io.mockk.impl.InternalPlatform

/**
 * Counts references to the very instance passed, without calling its `equals` or `hashCode`.
 */
class RefCounterMap<T> {
    val counter = InternalPlatform.weakMap<T, Int>()

    fun incrementRefCnt(cls: T) =
        synchronized(counter) {
            val cnt = counter[cls] ?: 0
            counter[cls] = cnt + 1
            cnt == 0
        }

    fun decrementRefCnt(cls: T) =
        synchronized(counter) {
            val cnt = counter[cls] ?: return true
            counter[cls] = cnt - 1
            cnt == 1
        }
}
