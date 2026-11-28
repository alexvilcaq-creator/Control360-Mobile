package com.tecsup.control360mobile.data.remote

import com.tecsup.control360mobile.domain.*

internal fun UserDto.toModel(): Account {
    if (id <= 0 || username.isBlank()) throw OperationError("El servidor devolvió una sesión inválida.")
    return Account(id, username, name, Role.fromCode(role))
}

internal fun <T, R> PageDto<T>.toModel(convert: (T) -> R) =
    Page(results.map(convert), count, next != null)

internal fun OrderDto.toModel(role: Role) = Order(
    id, customer, seller, assignee, OrderStatus.fromCode(status), total, created, updated,
    OrderAction.entries.filter { it.code in actions && it.allows(role) },
    items.orEmpty().map { OrderItem(it.productId, it.sku, it.name, it.quantity, it.location) },
    history.orEmpty().map { OrderEvent(it.id, OrderStatus.fromCode(it.status), it.actor, it.note, it.created) },
)

internal fun DashboardDto.toModel(role: Role): Dashboard {
    val counts = statuses.associate { OrderStatus.fromCode(it.status) to it.count }
    return Dashboard(
        pending, counts[OrderStatus.PREPARING] ?: 0, products, lowStock, counts,
        trend.map { TrendPoint(it.date, it.count) }, recent.map { it.toModel(role) },
    )
}

internal fun ProductDto.toModel() = Product(
    id, sku, barcode, name, description, category, categoryId, location, stock, minimum, price, active, updated,
)

internal fun AttendanceStateDto.toModel() = AttendanceState(
    linked, schedule?.let { Shift(it.name, it.starts, it.ends, it.workingToday) }, open, pending, canRequest,
)

internal fun AttendanceRequestDto.toModel() = AttendanceRequest(
    id, worker, shift, day, Punch.fromCode(action), RequestStatus.fromCode(status), requested, decided, reviewer, note,
)

internal fun AttendanceRecordDto.toModel() =
    AttendanceRecord(id, worker, shift, day, clockIn, clockOut)

internal fun NoticeDto.toModel() = Notice(id, kind, message, orderId, productId, created, readAt)
