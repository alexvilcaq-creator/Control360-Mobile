package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.*
import org.junit.Assert.*
import org.junit.Test

class DemoOrderTest {
    @Test
    fun aSellerOrderJoinsTheQueueAndReservesStockOnce() {
        val store = DemoStore()
        val seller = DemoStore.account(Role.SELLER)
        val product = store.products.first()
        val input = OrderSubmission("request", store.customers.first().id, listOf(OrderLine(product.id, 2)))

        val entry = store.placeOrder(seller, input)
        assertEquals(entry, store.orders.first())
        assertEquals(OrderStatus.PENDING, entry.value.status)
        assertEquals(Role.SELLER, entry.seller)
        assertNull(entry.workerId)
        assertEquals(product.locationId, entry.value.items.single().locationDetail?.id)
        assertEquals(entry.value.id, store.placeOrder(seller, input).value.id)
        assertEquals(product.stock - 2, store.products.first().stock)
        assertEquals(entry.value.id, store.notices.first().value.orderId)
        assertTrue(Role.WAREHOUSE in store.notices.first().recipients)

        store.releaseReservation(entry.value, entry.value.updated)
        store.releaseReservation(entry.value, entry.value.updated)
        assertEquals(product.stock, store.products.first().stock)
    }
}
