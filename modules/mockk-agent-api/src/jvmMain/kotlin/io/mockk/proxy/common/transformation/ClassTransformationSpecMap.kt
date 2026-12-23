package io.mockk.proxy.common.transformation

import io.mockk.proxy.common.transformation.TransformationType.CONSTRUCTOR
import io.mockk.proxy.common.transformation.TransformationType.SIMPLE
import io.mockk.proxy.common.transformation.TransformationType.STATIC
import java.lang.ref.WeakReference
import java.util.ArrayDeque
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The agent's registry of what to weave into which class. The constructor parameters exist for
 * tests of the retirement of classes that are no longer intercepted (see [retired]); they are not
 * meant to be used by anything but those tests.
 */
class ClassTransformationSpecMap(
    private val maxRetired: Int = DEFAULT_MAX_RETIRED,
    private val retiredIdleNanos: Long = DEFAULT_RETIRED_IDLE_NANOS,
    private val nanoTime: () -> Long = System::nanoTime,
    scheduler: ((delayNanos: Long, task: Runnable) -> Unit)? = null,
) {
    private val classSpecs = WeakHashMap<Class<*>, ClassTransformationSpec>()
    private val transformationLock = ReentrantLock(true)
    private val specLock = ReentrantLock()

    /**
     * What the last successful retransformation wove into each class. It differs from
     * [classSpecs] for a retired class: its interception counts are zero, but it was not
     * retransformed back yet. A class that is absent has unknown or original bytecode.
     */
    private val installed = WeakHashMap<Class<*>, ClassTransformationSpec>()

    /**
     * Classes whose interception counts dropped to zero but that are still woven, oldest first.
     * Retransforming a JDK class such as `java.lang.Object` or `java.lang.Enum` deoptimizes all
     * compiled code that depends on it, which costs far more than the bookkeeping. A suite that
     * mocks and unmocks the same classes in every test would pay for two retransformations per
     * test, so a class is kept woven until it is requested again (which then needs no
     * retransformation). One that nobody requested for [retiredIdleNanos], or that is older
     * than the [maxRetired] newest retired classes, is retransformed back: an idle class that
     * stays woven slows down every call of it for the rest of the JVM lifetime (#1289). The
     * queue only holds weak references, so it does not keep a class alive.
     */
    private val retired = ArrayDeque<RetiredClass>()

    /** The classes in [retired], for a lookup that does not scan the queue. */
    private val retiredMembers: MutableSet<Class<*>> = Collections.newSetFromMap(WeakHashMap())

    private class RetiredClass(
        val cls: WeakReference<Class<*>>,
        val since: Long,
    )

    private val failedReverts = WeakHashMap<Class<*>, Int>()

    private var revertRequest: TransformationRequest? = null
    private var revertAction: ((TransformationRequest) -> Unit)? = null
    private var sweepScheduled = false

    private val sweeper by lazy {
        ScheduledThreadPoolExecutor(1) { r ->
            Thread(r, "mockk-retired-class-sweeper").apply {
                isDaemon = true
                contextClassLoader = null
            }
        }.apply { removeOnCancelPolicy = true }
    }

    private val schedule: (Long, Runnable) -> Unit =
        scheduler ?: { delayNanos, task -> sweeper.schedule(task, delayNanos, TimeUnit.NANOSECONDS) }

    fun applyTransformation(
        request: TransformationRequest,
        retransformClasses: (TransformationRequest) -> Unit,
    ) = transformationLock.withLock {
        val result = linkedSetOf<Class<*>>()
        // Classes whose interception counts all returned to zero.
        val exhausted = mutableListOf<Class<*>>()
        // Retired classes that are idle by now. They are retransformed back on their own, not
        // together with the request: a class the JVM cannot retransform (one whose static
        // initializer failed, for example) would fail the request of an unrelated mock.
        val evicted = linkedSetOf<Class<*>>()
        val evictedExhausted = mutableListOf<Class<*>>()

        specLock.withLock {
            for (cls in request.classes) {
                val spec =
                    classSpecs[cls]
                        ?: ClassTransformationSpec(cls)

                val diff = if (request.untransform) -1 else 1

                val newSpec =
                    when (request.type) {
                        SIMPLE -> spec.copy(simpleIntercept = spec.simpleIntercept + diff)
                        STATIC -> spec.copy(staticIntercept = spec.staticIntercept + diff)
                        CONSTRUCTOR -> spec.copy(constructorIntercept = spec.constructorIntercept + diff)
                    }

                classSpecs[cls] = newSpec

                if (!newSpec.shouldDoSomething) {
                    exhausted.add(cls)
                    if (maxRetired > 0 && installed[cls] != null) {
                        // Leave the bytecode as it is: see [retired]. No zero-count record may
                        // stay behind: a retransformation of the class by someone else would
                        // read it and revert the class while it is still counted as woven.
                        classSpecs.remove(cls)
                        retire(cls)
                        continue
                    }
                }

                val woven = installed[cls]
                if (woven == null) {
                    if (newSpec.shouldDoSomething) result.add(cls)
                } else if (!(woven sameTransforms newSpec)) {
                    result.add(cls)
                }
            }

            evictRetired(evicted, evictedExhausted)
        }

        if (evicted.isNotEmpty()) {
            revertEvicted(evicted, evictedExhausted, request.copy(untransform = true), retransformClasses)
        }

        if (request.untransform) {
            specLock.withLock {
                revertRequest = request.copy(classes = emptySet())
                revertAction = retransformClasses
            }
        }
        settle(request.copy(classes = result), exhausted, retransformClasses)
    }

    private fun settle(
        request: TransformationRequest,
        exhausted: List<Class<*>>,
        retransformClasses: (TransformationRequest) -> Unit,
    ) {
        val result = request.classes
        try {
            retransformClasses(request)
            specLock.withLock {
                for (cls in result) {
                    val spec = classSpecs[cls]
                    if (spec != null && spec.shouldDoSomething) installed[cls] = spec else installed.remove(cls)
                }
            }
        } catch (ex: Throwable) {
            // The bytecode is in an unknown state: make the next request retransform.
            specLock.withLock { result.forEach { installed.remove(it) } }
            throw ex
        } finally {
            // All interception counts are back to zero: drop the record so the registry does not
            // accumulate entries for classes that are no longer intercepted (issue #1289). A class
            // that can be unloaded would get rid of the entry anyway; JDK classes never unload,
            // so a lingering record would stay forever. The record is only dropped once the class
            // has been retransformed back: the transformers find it and hand the runtime an
            // uninstrumented version of the class, which is how the Android agent reverts a
            // class (#1630).
            specLock.withLock {
                for (cls in exhausted) {
                    // The transformers drop such a record themselves when they read it.
                    if (classSpecs[cls]?.shouldDoSomething == false) {
                        classSpecs.remove(cls)
                    }
                }
            }
        }
    }

    private fun retire(cls: Class<*>) {
        retired.removeIf { it.cls.get().let { c -> c == null || c === cls } }
        retired.addLast(RetiredClass(WeakReference(cls), nanoTime()))
        retiredMembers.add(cls)
        scheduleSweep(retiredIdleNanos)
    }

    private fun scheduleSweep(delayNanos: Long) {
        if (sweepScheduled) return
        sweepScheduled = true
        try {
            schedule(delayNanos) { sweepIdleRetired() }
        } catch (ignored: Throwable) {
            // No sweeper available (for example a rejected task): the next retirement tries again.
            sweepScheduled = false
        }
    }

    /** Retransforms back the retired classes that were not requested for [retiredIdleNanos]. */
    private fun sweepIdleRetired() {
        try {
            transformationLock.withLock {
                val result = linkedSetOf<Class<*>>()
                val exhausted = mutableListOf<Class<*>>()
                var request: TransformationRequest? = null
                var action: ((TransformationRequest) -> Unit)? = null
                specLock.withLock {
                    sweepScheduled = false
                    evictRetired(result, exhausted)
                    request = revertRequest
                    action = revertAction
                    retired.peekFirst()?.let {
                        scheduleSweep(maxOf(0L, retiredIdleNanos - (nanoTime() - it.since)))
                    }
                }
                val revert = request
                val retransform = action
                if (revert != null && retransform != null && result.isNotEmpty()) {
                    revertEvicted(result, exhausted, revert, retransform)
                }
            }
        } catch (ignored: Throwable) {
            // A failing sweep must not kill the sweeper thread.
        }
    }

    /**
     * Retransforms the [evicted] classes back. A failure does not propagate: the classes stay
     * retired and are tried again later, see [retireAgain].
     */
    private fun revertEvicted(
        evicted: Set<Class<*>>,
        exhausted: List<Class<*>>,
        request: TransformationRequest,
        retransformClasses: (TransformationRequest) -> Unit,
    ) {
        val woven = specLock.withLock { evicted.associateWith { installed[it] } }
        try {
            settle(request.copy(classes = evicted), exhausted, retransformClasses)
            specLock.withLock { evicted.forEach { failedReverts.remove(it) } }
        } catch (ex: Throwable) {
            retireAgain(woven)
        }
    }

    /**
     * A revert that failed leaves the class woven: put it back among the retired classes so a
     * later sweep tries again, up to [MAX_REVERT_ATTEMPTS] times.
     */
    private fun retireAgain(woven: Map<Class<*>, ClassTransformationSpec?>) =
        specLock.withLock {
            for ((cls, spec) in woven) {
                val failures = (failedReverts[cls] ?: 0) + 1
                failedReverts[cls] = failures
                if (spec != null && failures < MAX_REVERT_ATTEMPTS && classSpecs[cls] == null) {
                    installed[cls] = spec
                    retire(cls)
                }
            }
        }

    /**
     * Moves the oldest retired classes that exceed [maxRetired] to [result] for retransforming
     * back. Classes that were requested again since are no longer retired. A zero-count record
     * is put back for the retransformation, as the Android agent reverts a class from it, and
     * dropped again with the other [exhausted] ones.
     */
    private fun evictRetired(
        result: MutableSet<Class<*>>,
        exhausted: MutableList<Class<*>>,
    ) {
        retired.removeIf { r ->
            val cls = r.cls.get()
            val requestedAgain = cls != null && classSpecs[cls]?.shouldDoSomething == true
            if (requestedAgain) retiredMembers.remove(cls)
            cls == null || requestedAgain
        }
        val now = nanoTime()
        while (retired.size > maxRetired || (retired.peekFirst()?.let { now - it.since >= retiredIdleNanos } == true)) {
            val cls = retired.pollFirst()?.cls?.get() ?: continue
            retiredMembers.remove(cls)
            if (classSpecs[cls] == null) {
                classSpecs[cls] = ClassTransformationSpec(cls)
            }
            exhausted.add(cls)
            result.add(cls)
        }
    }

    fun shouldTransform(clazz: Class<*>?) =
        specLock.withLock {
            classSpecs[clazz] != null || wovenWhileRetired(clazz) != null
        }

    operator fun get(clazz: Class<*>?) =
        specLock.withLock {
            val spec = classSpecs[clazz] ?: return@withLock wovenWhileRetired(clazz)
            if (!spec.shouldDoSomething) {
                classSpecs.remove(clazz)
            }
            spec
        }

    /**
     * What a retired class has woven into it. A retransformation of the class that mockk did not
     * ask for, for example by a debugger or a coverage agent, must weave the same advice again:
     * [installed] says the class is still woven, so a later request relies on it.
     */
    private fun wovenWhileRetired(clazz: Class<*>?): ClassTransformationSpec? =
        if (clazz != null && clazz in retiredMembers) installed[clazz] else null

    fun transformationMap(request: TransformationRequest): Map<String, String> =
        specLock.withLock {
            request.classes.associate { it.simpleName to classSpecs[it].toString() }
        }
}

private const val DEFAULT_MAX_RETIRED = 256
private const val MAX_REVERT_ATTEMPTS = 3
private val DEFAULT_RETIRED_IDLE_NANOS = TimeUnit.SECONDS.toNanos(2)
