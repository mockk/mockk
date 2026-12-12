@file:Suppress("CONTEXT_RECEIVERS_DEPRECATED")

package io.mockk.context

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

interface Session

data class Order(
    val id: String,
)

data class Item(
    val name: String,
)

context(Session)
fun placeOrder(
    order: Order,
    item: Item,
): Result<Order> = order.placeOrder(item)

fun Order.placeOrder(item: Item): Result<Order> = Result.success(Order("$id, ${item.name}"))

class OrderRepository {
    context(Session)
    fun find(id: Int): Result<String> = find(id.toString())

    fun find(key: String): Result<String> = Result.success("found $key")
}

/**
 * A function with a context receiver must not keep a function of the same name from returning
 * the stubbed `Result` (issue #1232).
 */
class ContextReceiverSameNameTest {
    private val session = object : Session {}

    @AfterTest
    fun tearDown() {
        unmockkStatic(FILE_FACADE)
    }

    @Test
    fun extensionFunctionReturnsTheStubbedResult() {
        mockkStatic(FILE_FACADE)
        every { any<Order>().placeOrder(any()) } returns Result.success(Order("stubbed"))

        assertEquals(Result.success(Order("stubbed")), Order("1").placeOrder(Item("pen")))
    }

    @Test
    fun contextFunctionGetsTheStubbedResultOfTheExtensionFunction() {
        mockkStatic(FILE_FACADE)
        every { any<Order>().placeOrder(any()) } returns Result.success(Order("stubbed"))

        assertEquals(Result.success(Order("stubbed")), with(session) { placeOrder(Order("1"), Item("pen")) })
    }

    @Test
    fun memberFunctionReturnsTheStubbedResult() {
        val repository = mockk<OrderRepository>()
        every { repository.find("a") } returns Result.success("stubbed")

        assertEquals(Result.success("stubbed"), repository.find("a"))
    }

    private companion object {
        const val FILE_FACADE = "io.mockk.context.ContextReceiverSameNameTestKt"
    }
}
