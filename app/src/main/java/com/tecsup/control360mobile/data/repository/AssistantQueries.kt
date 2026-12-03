package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.*
import java.math.BigDecimal
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale

internal data class AssistantSchedules(
    val reviewed: Int,
    val active: Int,
    val schedules: List<FirebaseShiftSchedule>,
)

internal class AssistantQueries(
    private val role: Role,
    private val products: suspend () -> List<Product>,
    private val orders: suspend () -> List<Order>,
    private val locations: suspend () -> List<WarehouseLocation>,
    private val payments: suspend () -> List<Payment>,
    private val incidents: suspend () -> List<InventoryIncident>,
    private val attendance: suspend () -> List<AttendanceRecord>,
    private val staff: suspend () -> List<StaffAccount>,
    private val schedules: suspend () -> AssistantSchedules,
    private val locateItems: suspend (List<OrderItem>) -> List<OrderItem> = { it },
) {
    suspend fun read(plan: List<AssistantQuery>): List<AssistantSection> {
        // Check every operation before starting any read, including mixed requests.
        if (plan.any { !it.topic.allows(role) || it.highestPrice && !role.canUsePayments || it.calculation?.allows(role) == false }) {
            throw OperationError(
                "Tu puesto no tiene permiso para una parte de esta consulta. Pregunta por los módulos disponibles para tu cuenta.", 403,
            )
        }
        if (plan.any { it.calculation?.supports(it.topic) == false }) {
            throw OperationError("Ese cálculo no es compatible con los registros solicitados.", 422)
        }
        var catalog: List<Product>? = null
        var currentOrders: List<Order>? = null
        var currentPayments: List<Payment>? = null
        var currentIncidents: List<InventoryIncident>? = null
        var currentAttendance: List<AttendanceRecord>? = null
        return plan.map { query ->
            when (query.topic) {
                AssistantTopic.INVENTORY -> inventory(query, catalog ?: products().also { catalog = it })
                AssistantTopic.ORDERS -> orders(query, currentOrders ?: orders().also { currentOrders = it })
                AssistantTopic.PREPARATION -> preparation(query, currentOrders ?: orders().also { currentOrders = it })
                AssistantTopic.LOCATIONS -> locations(query, locations())
                AssistantTopic.PAYMENTS -> payments(query, currentPayments ?: payments().also { currentPayments = it })
                AssistantTopic.INCIDENTS -> incidents(query, currentIncidents ?: incidents().also { currentIncidents = it })
                AssistantTopic.ATTENDANCE -> attendance(query, currentAttendance ?: attendance().also { currentAttendance = it })
                AssistantTopic.STAFF -> staff(staff())
                AssistantTopic.SHIFTS -> shifts(schedules())
            }
        }
    }

    private fun inventory(query: AssistantQuery, catalog: List<Product>): AssistantSection {
        val (filterTitle, products) = when (query.inventory) {
            AssistantInventoryFilter.ALL -> "Inventario actual" to catalog
            AssistantInventoryFilter.ACTIVE -> "Productos activos" to catalog.filter(Product::active)
            AssistantInventoryFilter.INACTIVE -> "Productos inactivos" to catalog.filterNot(Product::active)
            AssistantInventoryFilter.LOW -> "Productos en el mínimo o por debajo" to catalog.filter { it.active && it.lowStock }
            AssistantInventoryFilter.OUT -> "Productos agotados" to catalog.filter { it.active && it.stock == 0 }
            AssistantInventoryFilter.AVAILABLE -> "Productos disponibles" to catalog.filter { it.active && it.stock > 0 }
        }
        val title = when {
            query.highestPrice -> "Mayor precio de venta"
            query.inventory == AssistantInventoryFilter.ALL && query.detail == AssistantDetail.LIST -> "Lista de productos"
            else -> filterTitle
        }
        val filtered = products.filter { it.matches(query.term) && (!query.highestPrice || it.active) }
        query.calculation?.let { calculation ->
            return calculation.section(title, null, filtered.map { product ->
                val value = when (calculation.measure) {
                    AssistantMeasure.STOCK -> product.stock.toBigDecimal()
                    AssistantMeasure.RESERVED -> product.heldStock?.toBigDecimal()
                    AssistantMeasure.SALE_PRICE -> product.price.toBigDecimalOrNull()
                    AssistantMeasure.STOCK_VALUE -> product.price.toBigDecimalOrNull()?.multiply(product.stock.toBigDecimal())
                    else -> null
                }
                val location = if (query.detail == AssistantDetail.LOCATION) " · ${product.location ?: "Ubicación sin registrar"}" else ""
                AssistantCalculationRow(value, product.category.ifBlank { "Sin categoría" },
                    "${product.name} (${product.sku})$location", productLink(product, query.detail))
            }, DETAIL_LIMIT)
        }
        if (filtered.isEmpty()) return emptySection(title)
        val matches = if (query.highestPrice) highestPriced(filtered) else filtered
        if (!query.highestPrice && query.detail == AssistantDetail.SUMMARY && query.term == null &&
            query.inventory == AssistantInventoryFilter.ALL
        ) {
            val active = matches.filter(Product::active)
            return AssistantSection(title, buildList {
                add("${active.size} productos activos, de ${matches.size} visibles en el catálogo.")
                add("${active.count { it.stock > 0 }} con existencias disponibles.")
                add("${active.count { it.lowStock }} en el mínimo o por debajo, incluidos ${active.count { it.stock == 0 }} agotados.")
                add("${active.sumOf { it.stock.toLong() }} unidades disponibles entre los productos activos.")
                val reserved = active.mapNotNull(Product::heldStock)
                if (reserved.size == active.size) add("${reserved.sumOf(Int::toLong)} unidades reservadas.")
                else add("Hay productos sin información de unidades reservadas.")
            })
        }
        val visible = matches.sortedWith(compareBy<Product> { it.stock }.thenBy { it.name }).take(DETAIL_LIMIT)
        return AssistantSection(title, buildList {
            if (!query.highestPrice) add("${matches.size} productos coinciden con la consulta.")
            else if (matches.size > 1) add("${matches.size} productos empatan en el mayor precio de venta.")
            if (matches.size > visible.size) add("Se muestran los primeros ${visible.size}. Puedes precisar el nombre o SKU.")
            visible.forEach { product ->
                val place = product.location ?: "Ubicación sin registrar"
                val units = "${product.stock} disponibles · mínimo ${product.minimum}"
                val held = product.heldStock?.let { "$it reservadas" } ?: "Reserva sin datos"
                val price = if (role.canUsePayments) " · S/ ${product.price}" else ""
                val details = if (query.detail == AssistantDetail.LOCATION) place else "$units · $held$price · $place"
                add("${product.name} (${product.sku}) · $details${if (product.active) "" else " · Inactivo"}")
            }
        }, visible.map { productLink(it, query.detail) })
    }

    private fun productLink(product: Product, detail: AssistantDetail): AssistantLink {
        val id = product.locationId
        val place = product.location
        return if (detail == AssistantDetail.LOCATION && id != null && place != null) {
            AssistantLink.Shelf(id, place, "Ver ${product.name} en el mapa")
        } else AssistantLink.Product(product.id, "Ver ${product.name}")
    }

    private fun highestPriced(products: List<Product>): List<Product> {
        val prices = products.map { product ->
            product.price.toBigDecimalOrNull()
                ?: throw OperationError("Hay productos con un precio de venta incompleto. Revisa sus fichas de inventario.", 422)
        }
        val maximum = prices.max()
        return products.filterIndexed { index, _ -> prices[index].compareTo(maximum) == 0 }
    }

    private fun locations(query: AssistantQuery, locations: List<WarehouseLocation>): AssistantSection {
        val matches = locations.filter { query.term.matches(it.label, it.aisleCode) }
        if (matches.isEmpty()) return emptySection("Estantes registrados")
        val visible = matches.take(DETAIL_LIMIT)
        return AssistantSection("Estantes registrados", listOf("${matches.size} ubicaciones coinciden.") + visible.map { it.label } +
            limitNotice(matches.size, visible.size), visible.map { AssistantLink.Shelf(it.id, it.label, "Ver ${it.label} en el mapa") })
    }

    private suspend fun orders(query: AssistantQuery, orders: List<Order>): AssistantSection {
        val selected = orders.filter { order ->
            (query.state == null || query.state == order.status.code) &&
                (query.term.matches(order.code) || order.items.any { query.term.matches(it.name, it.sku) })
        }
        val period = query.period(selected) { it.created.operationDay() }
        val matching = period.records
        val title = if (role == Role.WAREHOUSE) "Mis pedidos asignados" else "Pedidos"
        query.calculation?.let { calculation ->
            return calculation.section(title, period.note, matching.map { order ->
                val value = when (calculation.measure) {
                    AssistantMeasure.ORDER_AMOUNT -> order.total.toBigDecimalOrNull()
                    AssistantMeasure.ORDER_UNITS -> order.items.filter {
                        query.term.matches(order.code) || query.term.matches(it.name, it.sku)
                    }.sumOf { it.quantity.toLong() }.toBigDecimal()
                    else -> null
                }
                val group = when (calculation.groupBy) {
                    AssistantGroup.DAY -> order.created.operationDay()?.toString()
                    AssistantGroup.STATUS -> order.status.label
                    else -> null
                }
                AssistantCalculationRow(value, group, "${order.code} · ${order.status.label}", AssistantLink.Order(order.id, "Abrir ${order.code}"))
            }, DETAIL_LIMIT)
        }
        if (query.detail == AssistantDetail.LOCATION) return orderPickup(query, matching, period.note)
        if (matching.isEmpty()) return emptySection(title, period.note)
        val groups = matching.groupingBy(Order::status).eachCount()
        val visible = if (query.detail != AssistantDetail.SUMMARY || query.term != null) matching.take(DETAIL_LIMIT) else emptyList()
        return AssistantSection(title, buildList {
            add("${matching.size} pedidos coinciden.")
            period.note?.let(::add)
            OrderStatus.entries.forEach { status -> groups[status]?.let { add("${status.label}: $it") } }
            if (role.canUsePayments) {
                val delivered = matching.filter { it.status == OrderStatus.DELIVERED }
                if (delivered.isNotEmpty()) {
                    val amounts = delivered.mapNotNull { it.total.toBigDecimalOrNull() }
                    if (amounts.size == delivered.size) {
                        add("Importe de pedidos entregados: S/ ${amounts.fold(BigDecimal.ZERO, BigDecimal::add).toPlainString()}")
                    } else add("Hay pedidos entregados con importes incompletos.")
                }
            }
            visible.forEach { add("${it.code} · ${it.status.label}") }
            if (visible.isNotEmpty()) addAll(limitNotice(matching.size, visible.size))
        }, visible.map { AssistantLink.Order(it.id, "Abrir ${it.code}") })
    }

    private suspend fun preparation(query: AssistantQuery, orders: List<Order>): AssistantSection {
        val pending = orders.filter { it.status == OrderStatus.ACCEPTED || it.status == OrderStatus.PREPARING }
        val period = query.period(pending) { it.created.operationDay() }
        val orderLines = period.records.filter { order ->
            query.term.matches(order.code) || order.items.any { query.term.matches(it.name, it.sku) }
        }
        if (query.detail == AssistantDetail.LOCATION) return orderPickup(query, orderLines, period.note)
        val byProduct = orderLines.flatMap { order ->
            order.items.filter { query.term.matches(order.code) || query.term.matches(it.name, it.sku) }
        }.groupBy(OrderItem::productId).values.sortedByDescending { items -> items.sumOf { it.quantity.toLong() } }
        if (byProduct.isEmpty()) return emptySection("Productos por preparar", period.note)
        val visible = byProduct.take(DETAIL_LIMIT)
        return AssistantSection("Productos por preparar", buildList {
            add("${orderLines.size} pedidos aceptados o en preparación. La app registra las cantidades por pedido completo.")
            period.note?.let(::add)
            visible.forEach { items ->
                val item = items.first()
                add("${item.name} (${item.sku}) · ${items.sumOf { it.quantity.toLong() }} unidades solicitadas")
            }
            addAll(limitNotice(byProduct.size, visible.size))
        }, orderLines.take(3).map { AssistantLink.Order(it.id, "Abrir ${it.code}") })
    }

    private suspend fun orderPickup(query: AssistantQuery, orders: List<Order>, period: String?): AssistantSection {
        val title = "Dónde recoger los productos"
        val entries = orders.flatMap { order ->
            order.items.filter { query.term.matches(order.code) || query.term.matches(it.name, it.sku) }
                .map { order.code to it }
        }
        if (entries.isEmpty()) return emptySection(title, period)
        val visible = entries.take(DETAIL_LIMIT)
        val located = locateItems(visible.map { it.second })
        return AssistantSection(title, buildList {
            period?.let(::add)
            visible.zip(located).forEach { (entry, item) ->
                add("${entry.first} · ${item.name} (${item.sku}) · ${item.quantity} u. · ${item.locationLabel ?: "Sin ubicación asignada"}")
            }
            addAll(limitNotice(entries.size, visible.size))
        }, located.mapNotNull(OrderItem::locationDetail).distinctBy(WarehouseLocation::id).map {
            AssistantLink.Shelf(it.id, it.label, "Ver ${it.label} en el mapa")
        })
    }

    private fun payments(query: AssistantQuery, payments: List<Payment>): AssistantSection {
        val state = query.state ?: "paid".takeIf { query.calculation?.measure == AssistantMeasure.PAYMENT_AMOUNT }
        val selected = payments.filter {
            (state == null || state == it.status) &&
                query.term.matches(it.number, "PED-${it.orderId}", "PED-${it.orderId.toString().padStart(4, '0')}", it.method, it.methodLabel)
        }
        val period = query.period(selected) { it.created.operationDay() }
        val matching = period.records
        query.calculation?.let { calculation ->
            val title = when (state) {
                "voided" -> "Cobros anulados"
                "paid" -> "Cobros vigentes"
                else -> "Cobros registrados"
            }
            return calculation.section(title, period.note, matching.map { payment ->
                val group = when (calculation.groupBy) {
                    AssistantGroup.DAY -> payment.created.operationDay()?.toString()
                    AssistantGroup.STATUS -> payment.statusLabel
                    AssistantGroup.PAYMENT_METHOD -> payment.methodLabel
                    else -> null
                }
                AssistantCalculationRow(payment.amount.toBigDecimalOrNull(), group, "${payment.number} · ${payment.methodLabel}")
            }, DETAIL_LIMIT)
        }
        if (matching.isEmpty()) return emptySection("Cobros registrados", period.note)
        val active = matching.filter(Payment::isPaid)
        val paid = active.mapNotNull { it.amount.toBigDecimalOrNull() }
        return AssistantSection("Cobros registrados", buildList {
            period.note?.let(::add)
            add("${active.size} cobros vigentes y ${matching.count { it.status == "voided" }} anulados.")
            if (paid.size == active.size) add("Total cobrado vigente: S/ ${paid.fold(BigDecimal.ZERO, BigDecimal::add).toPlainString()}")
            else add("El total no está disponible porque hay cobros con importes incompletos.")
            val unknown = matching.count { !it.isPaid && it.status != "voided" }
            if (unknown > 0) add("$unknown cobros tienen estado desconocido.")
        })
    }

    private fun incidents(query: AssistantQuery, incidents: List<InventoryIncident>): AssistantSection {
        val selected = incidents.filter {
            (query.state == null || query.state == it.status?.code) && query.term.matches(it.product.orEmpty(), it.kindLabel)
        }
        val period = query.period(selected) { it.created.operationDay() }
        val matching = period.records
        query.calculation?.let { calculation ->
            return calculation.section("Incidencias registradas", period.note, matching.map { incident ->
                val group = when (calculation.groupBy) {
                    AssistantGroup.DAY -> incident.created.operationDay()?.toString()
                    AssistantGroup.STATUS -> incident.status?.label
                    AssistantGroup.INCIDENT_TYPE -> incident.kindLabel
                    else -> null
                }
                AssistantCalculationRow(group = group)
            }, DETAIL_LIMIT)
        }
        if (matching.isEmpty()) return emptySection("Incidencias registradas", period.note)
        return AssistantSection("Incidencias registradas", buildList {
            period.note?.let(::add)
            add("${matching.size} incidencias coinciden.")
            matching.groupingBy { it.status?.label ?: "Estado desconocido" }.eachCount().forEach { (status, count) ->
                add("$status: $count")
            }
            if (query.detail == AssistantDetail.LIST) matching.groupingBy(InventoryIncident::kindLabel).eachCount().forEach { (kind, count) ->
                add("$kind: $count")
            }
        })
    }

    private fun attendance(query: AssistantQuery, records: List<AttendanceRecord>): AssistantSection {
        val selected = records.filter {
            when (query.state) {
                "late" -> (it.lateMinutes ?: 0) > 0
                "open" -> it.clockOut == null
                "closed" -> it.clockOut != null
                else -> true
            }
        }
        val period = query.period(selected) { runCatching { LocalDate.parse(it.day) }.getOrNull() }
        val matching = period.records
        query.calculation?.let { calculation ->
            return calculation.section("Asistencia registrada", period.note, matching.map { record ->
                AssistantCalculationRow(record.lateMinutes?.toBigDecimal(), record.day, record.day)
            }, DETAIL_LIMIT)
        }
        if (matching.isEmpty()) return emptySection("Asistencia registrada", period.note)
        return AssistantSection("Asistencia registrada", buildList {
            period.note?.let(::add)
            add("${matching.size} jornadas registradas, ${matching.count { it.clockOut == null }} abiertas.")
            add("${matching.count { (it.lateMinutes ?: 0) > 0 }} jornadas con tardanza registrada.")
            val unknown = matching.count { it.lateMinutes == null }
            if (unknown > 0) add("$unknown jornadas no tienen minutos de tardanza registrados.")
        })
    }

    private fun staff(accounts: List<StaffAccount>): AssistantSection {
        if (accounts.isEmpty()) return emptySection("Cuentas del personal")
        return AssistantSection("Cuentas del personal", accounts.groupBy(StaffAccount::role).map { (role, accounts) ->
            "${role.label} · ${accounts.count { it.active }} activas · ${accounts.count { !it.active }} desactivadas"
        })
    }

    private fun shifts(records: AssistantSchedules): AssistantSection = AssistantSection("Turnos del personal", buildList {
        add("${records.schedules.size} horarios configurados entre ${records.reviewed} cuentas activas consultadas.")
        if (records.active > records.reviewed) add("Hay ${records.active} cuentas activas en total. El resultado muestra una revisión parcial.")
        val weekdays = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
        records.schedules.groupingBy { schedule ->
            val days = schedule.days.sorted().joinToString { weekdays.getOrElse(it - 1) { "día sin registrar" } }
            "${schedule.starts} a ${schedule.ends} · $days"
        }.eachCount().forEach { (schedule, count) -> add("$schedule · $count cuentas") }
    })
}

private const val DETAIL_LIMIT = 8
private fun limitNotice(count: Int, shown: Int): List<String> =
    if (count > shown) listOf("Se muestran $shown de $count resultados.") else emptyList()

private fun emptySection(title: String, note: String? = null) =
    AssistantSection(title, listOfNotNull(note, "No hay registros que coincidan con la consulta."))

private fun Product.matches(term: String?) = term.matches(name, sku, category, barcode.orEmpty())
private fun String?.matches(vararg fields: String): Boolean {
    if (this == null) return true
    val words = searchable().split(' ').filter(String::isNotBlank)
    val haystack = fields.joinToString(" ").searchable()
    return words.isNotEmpty() && words.all(haystack::contains)
}

private val accents = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")
internal fun String.searchable() = Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(accents, "").replace(separators, " ").trim()

private data class AssistantPeriod<T>(val records: List<T>, val note: String?)
private fun <T> AssistantQuery.period(records: List<T>, date: (T) -> LocalDate?): AssistantPeriod<T> {
    val first = from ?: return AssistantPeriod(records, null)
    val last = to ?: first
    var incomplete = 0
    val matching = records.filter {
        val day = date(it)
        if (day == null) incomplete++
        day != null && day in first..last
    }
    val days = if (first == last) first.toString() else "del $first al $last"
    val omitted = if (incomplete > 0) " Se omitieron $incomplete registros sin fecha válida." else ""
    return AssistantPeriod(matching, "Período $days (Lima).$omitted")
}
