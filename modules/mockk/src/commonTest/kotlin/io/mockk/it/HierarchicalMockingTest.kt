package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals

class HierarchicalMockingTest {
    interface Goal {
        fun getRootTask(): Task
    }

    interface Task {
        fun getSubTask(): Task

        fun doIt(): Int
    }

    @Test
    fun hierarchicalMocking() {
        val foo =
            mockk<Goal> {
                every { getRootTask() } returns
                    mockk {
                        every { doIt() } returns 5
                    } andThen
                    mockk<Task> {
                        every { doIt() } returns 6 andThen 7

                        every { getSubTask() } returns
                            mockk {
                                every { doIt() } returns 8 andThen 9
                            }
                    }
            }

        assertEquals(5, foo.getRootTask().doIt())
        assertEquals(6, foo.getRootTask().doIt())
        assertEquals(7, foo.getRootTask().doIt())
        assertEquals(8, foo.getRootTask().getSubTask().doIt())
        assertEquals(9, foo.getRootTask().getSubTask().doIt())
    }

    interface Owner {
        val task: Task

        fun taskAt(index: Int): Task
    }

    @Test
    fun chainedStubOnStubbedChildMockKeepsItsAnswers() {
        val owner =
            mockk<Owner> {
                every { task } returns
                    mockk {
                        every { doIt() } returns 5
                    }
            }

        every { owner.task.getSubTask().doIt() } returns 6

        assertEquals(5, owner.task.doIt())
        assertEquals(6, owner.task.getSubTask().doIt())
    }

    @Test
    fun chainedStubOnStubbedChildMockWithArgumentsKeepsItsAnswers() {
        val owner = mockk<Owner>()
        every { owner.taskAt(1) } returns mockk { every { doIt() } returns 5 }

        every { owner.taskAt(1).getSubTask().doIt() } returns 6

        assertEquals(5, owner.taskAt(1).doIt())
        assertEquals(6, owner.taskAt(1).getSubTask().doIt())
    }

    @Test
    fun chainedVerifyGoesThroughStubbedChildMock() {
        val child = mockk<Task>(relaxed = true)
        val owner = mockk<Owner> { every { task } returns child }

        owner.task.doIt()

        verify { owner.task.doIt() }
    }
}
