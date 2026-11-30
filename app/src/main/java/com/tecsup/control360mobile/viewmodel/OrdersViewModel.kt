package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class OrderFilters(
    val query: String = "",
    val status: OrderStatus? = null,
    val assignedToMe: Boolean = false,
)

internal class OrdersViewModel(
    repository: Control360Repository,
    initialStatus: OrderStatus? = null,
    assignedToMe: Boolean = false,
) : PagedViewModel<OrderFilters, Order>(OrderFilters(status = initialStatus, assignedToMe = assignedToMe), { filters, page ->
    repository.orders(filters.query.trim(), filters.status, page, filters.assignedToMe)
})

internal class OrderViewModel(private val repository: Control360Repository, private val id: Long, val role: Role) :
    DetailViewModel<Order>({ repository.order(id) }) {

    private val _workers = MutableStateFlow<Content<List<Worker>>>(Content.Loading)
    val workers = _workers.asStateFlow()

    fun loadWorkers() {
        _workers.value = Content.Loading
        viewModelScope.launch {
            _workers.value = attempt { Read(repository.workers()) }.toContent()
        }
    }

    fun confirm(action: OrderAction, worker: Long?, note: String) {
        change("Pedido actualizado.") { current ->
            if (action !in current.actions) throw OperationError("La acción ya no está disponible.")
            if (action == OrderAction.ASSIGN && worker == null) throw OperationError("Selecciona un operario.")
            if (action == OrderAction.CANCEL && note.isBlank()) throw OperationError("Indica el motivo.")
            repository.transition(id, action, worker, note)
        }
    }

    fun recordPayment(method: PaymentMethod, cash: String, reference: String) {
        if (!role.canUsePayments) return
        change("Cobro registrado.") { order ->
            if (!order.canRecordPayment) throw OperationError("Actualiza el pedido para consultar su cobro.")
            val received = if (method == PaymentMethod.CASH) {
                cash.cashAmount()?.toPlainString() ?: throw OperationError("Indica un importe válido en efectivo.")
            } else null
            order.copy(payment = repository.recordPayment(id, method, received, reference))
        }
    }

    fun voidPayment(reason: String) {
        if (role != Role.ADMIN || reason.isBlank()) return
        change("Cobro anulado.") { order ->
            val payment = order.payment?.takeIf(Payment::isPaid)
                ?: throw OperationError("El pedido no tiene un cobro pagado para anular.")
            order.copy(payment = repository.voidPayment(payment.id, reason))
        }
    }
}
