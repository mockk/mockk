package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import org.w3c.dom.Document
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

// https://github.com/mockk/mockk/issues/1299
class Issue1299PlatformModuleClassMockTest {
    @AfterTest
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `Document from the java_xml module can be mocked without --add-opens`() {
        val doc = mockk<Document>()
        every { doc.documentElement } returns null
        assertEquals(null, doc.documentElement)
    }

    @Test
    fun `Document stub returns configured child element`() {
        val doc = mockk<Document>()
        val element = mockk<org.w3c.dom.Element>()
        every { doc.documentElement } returns element

        assertNotNull(doc.documentElement)
        assertEquals(element, doc.documentElement)
    }
}
