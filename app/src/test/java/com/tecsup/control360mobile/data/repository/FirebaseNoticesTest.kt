package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.Order
import com.tecsup.control360mobile.domain.Notice
import com.tecsup.control360mobile.domain.OrderEvent
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class FirebaseNoticesTest {
    private val pending = event(1, OrderStatus.PENDING)
    private val accepted = event(2, OrderStatus.ACCEPTED)
    private val reassigned = event(3, OrderStatus.ACCEPTED)
    private val preparing = event(4, OrderStatus.PREPARING)

    @Test
    fun warehouseSeesAssignmentAndLatestStateWithoutDuplicatingAcceptance() {
        val order = order(pending, accepted, reassigned)
        val assignment = orderNotices(order, Role.WAREHOUSE).single()
        assertEquals("order_assigned", assignment.kind)
        assertEquals(reassigned.created, assignment.created)

        val inProgress = orderNotices(order(pending, accepted, reassigned, preparing), Role.WAREHOUSE)
        assertEquals(listOf(assignment.kind, "order_preparing"), inProgress.map(Notice::kind))
        assertEquals(assignment.id, inProgress.first().id)
    }

    @Test
    fun staffStateNoticeKeepsItsReadKeyWhenAnUnrelatedUpdateOccurs() {
        val before = order(pending, accepted)
        val after = order(pending, accepted, reassigned).copy(updated = preparing.created)
        val original = orderNotices(before, Role.SELLER).single()

        assertEquals(original, orderNotices(after, Role.SELLER).single())
        assertEquals(original, orderNotices(after, Role.ADMIN).single())
        assertEquals(emptyList<Notice>(), orderNotices(order(pending), Role.ADMIN))
    }

    private fun order(vararg events: OrderEvent): Order = Order(
        123, "Tienda", "Ventas", "Almacén", events.last().status, "10.00",
        events.first().created, events.last().created, history = events.toList(),
    )

    private fun event(id: Long, status: OrderStatus) =
        OrderEvent(id, status, null, null, "2026-12-03T12:00:0${id}Z")
}
