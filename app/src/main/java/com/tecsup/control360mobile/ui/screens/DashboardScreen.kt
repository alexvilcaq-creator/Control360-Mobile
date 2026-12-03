package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.Dashboard
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.domain.Session
import com.tecsup.control360mobile.domain.TrendPoint
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content

@Composable
internal fun DashboardScreen(
    session: Session,
    content: Content<Dashboard>,
    refresh: () -> Unit,
    orders: (OrderStatus?, Boolean) -> Unit,
    inventory: (Boolean) -> Unit,
    attendance: () -> Unit,
    assistant: () -> Unit,
    orderDetail: (Long) -> Unit,
    warehouseMap: () -> Unit,
    scanner: () -> Unit,
    payments: () -> Unit,
    incidents: () -> Unit,
    modifier: Modifier = Modifier,
    createOrder: (() -> Unit)? = null,
    staff: (() -> Unit)? = null,
    reports: (() -> Unit)? = null,
    customers: (() -> Unit)? = null,
) {
    val role = session.account.role
    ScreenColumn(modifier) {
        if (createOrder != null) {
            PrimaryButton("Añadir pedido", createOrder, Modifier.fillMaxWidth(), icon = R.drawable.ic_orders)
        }
        if (role == Role.ADMIN && staff != null) {
            PrimaryButton("Gestionar cuentas", staff, Modifier.fillMaxWidth(), icon = R.drawable.ic_person)
        }
        DashboardHero(role)
        when (role) {
            Role.ADMIN -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickAccess("Historial de cobros", "Consulta y anula pagos", R.drawable.ic_receipt, Sky, payments, Modifier.weight(1f))
                    QuickAccess("Revisar incidencias", "Reportes de inventario", R.drawable.ic_warning, Amber, incidents, Modifier.weight(1f))
                }
                if (reports != null) {
                    OutlinedButton(reports, Modifier.fillMaxWidth()) { Text("Reportes y estadísticas") }
                }
                WarehouseMapLink(warehouseMap)
            }
            Role.SELLER -> {
                if (customers != null) {
                    OutlinedButton(customers, Modifier.fillMaxWidth()) { Text("Clientes") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickAccess("Escanear producto", "Precio y disponibilidad", R.drawable.ic_scan, Sky, scanner, Modifier.weight(1f))
                    QuickAccess(stringResource(R.string.assistant_name), "Consulta tus pedidos", R.drawable.ic_ai, Emerald, assistant, Modifier.weight(1f))
                }
            }
            Role.WAREHOUSE -> {
                PrimaryButton("Abrir cola de preparación", { orders(OrderStatus.PENDING, false) },
                    Modifier.fillMaxWidth(), icon = R.drawable.ic_package)
                WarehouseMapLink(warehouseMap)
            }
        }
        ContentPanel(content, refresh) { dashboard, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CacheNotice(cachedAt)
                SectionHeading(
                    when (role) {
                        Role.ADMIN -> "Resumen de gestión"
                        Role.SELLER -> "Actividad de ventas"
                        Role.WAREHOUSE -> "Preparación y existencias"
                    },
                    "Actualizar", refresh,
                )
                val metrics = when (role) {
                    Role.ADMIN -> buildList {
                        add(Metric("Pedidos pendientes", dashboard.pending.toString(), R.drawable.ic_orders, Amber) {
                            orders(OrderStatus.PENDING, false)
                        })
                        add(Metric("En preparación", dashboard.preparing.toString(), R.drawable.ic_work, Sky) {
                            orders(OrderStatus.PREPARING, false)
                        })
                        if (session.isFirebase) {
                            add(Metric("Pedidos entregados", dashboard.statuses.getOrDefault(OrderStatus.DELIVERED, 0).toString(),
                                R.drawable.ic_check, Emerald) { orders(OrderStatus.DELIVERED, false) })
                            dashboard.paidToday?.let {
                                add(Metric("Cobrado hoy", money(it), R.drawable.ic_receipt, Emerald, payments))
                            }
                        }
                        dashboard.pendingAttendance?.let { count ->
                            add(Metric("Solicitudes pendientes", count.toString(), R.drawable.ic_attendance, Amber, attendance))
                        }
                        dashboard.present?.let { count ->
                            add(Metric("Personal en jornada", count.toString(), R.drawable.ic_person, Emerald, attendance))
                        }
                        dashboard.registeredWorkers?.let { count ->
                            if (staff != null) add(Metric("Trabajadores registrados", count.toString(), R.drawable.ic_person, Emerald, staff))
                        }
                        dashboard.activeWorkers?.let { count ->
                            if (staff != null) add(Metric("Trabajadores activos", count.toString(), R.drawable.ic_person, Emerald, staff))
                        }
                        dashboard.late?.let { count ->
                            if (reports != null) add(Metric("Tardanzas de hoy", count.toString(), R.drawable.ic_calendar, Amber, reports))
                        }
                        val registered = dashboard.registeredProducts
                        add(Metric(if (registered == null) "Productos activos" else "Productos registrados",
                            (registered ?: dashboard.products).toString(), R.drawable.ic_inventory, Emerald) { inventory(false) })
                        add(Metric("Alertas de stock", dashboard.lowStock.toString(), R.drawable.ic_warning, Coral) { inventory(true) })
                    }
                    Role.SELLER -> buildList {
                        add(Metric("Mis pedidos registrados", dashboard.statuses.values.sum().toString(), R.drawable.ic_orders, Sky) {
                            orders(null, false)
                        })
                        add(Metric("Mis pedidos pendientes", dashboard.pending.toString(), R.drawable.ic_orders, Amber) {
                            orders(OrderStatus.PENDING, false)
                        })
                        dashboard.availableProducts?.let { count ->
                            add(Metric("Productos disponibles", count.toString(), R.drawable.ic_inventory, Emerald) { inventory(false) })
                        }
                        add(Metric("Mis pedidos por entregar", dashboard.statuses.getOrDefault(OrderStatus.READY, 0).toString(),
                            R.drawable.ic_package, Amber) { orders(OrderStatus.READY, false) })
                        add(Metric("Mis pedidos entregados", dashboard.statuses.getOrDefault(OrderStatus.DELIVERED, 0).toString(),
                            R.drawable.ic_check, Emerald) { orders(OrderStatus.DELIVERED, false) })
                        dashboard.paidToday?.let { add(Metric("Cobrado hoy", money(it), R.drawable.ic_receipt, Emerald, payments)) }
                        dashboard.paidCount?.let { add(Metric("Cobros de hoy", it.toString(), R.drawable.ic_calendar, Sky, payments)) }
                    }
                    Role.WAREHOUSE -> buildList {
                        val assigned = dashboard.assigned
                            ?: (dashboard.statuses.getOrDefault(OrderStatus.ACCEPTED, 0) + dashboard.preparing)
                        add(Metric("Por aceptar", dashboard.pending.toString(), R.drawable.ic_orders, Amber) { orders(OrderStatus.PENDING, false) })
                        add(Metric("Asignados activos", assigned.toString(), R.drawable.ic_work, Sky) { orders(null, true) })
                        add(Metric("En preparación", dashboard.preparing.toString(), R.drawable.ic_work, Sky) { orders(OrderStatus.PREPARING, false) })
                        add(Metric("Preparación completada", dashboard.statuses.getOrDefault(OrderStatus.READY, 0).toString(),
                            R.drawable.ic_check, Emerald) { orders(OrderStatus.READY, false) })
                        add(Metric("Entregados", dashboard.statuses.getOrDefault(OrderStatus.DELIVERED, 0).toString(),
                            R.drawable.ic_receipt, Emerald) { orders(OrderStatus.DELIVERED, false) })
                        add(Metric("Alertas de stock", dashboard.lowStock.toString(), R.drawable.ic_warning, Coral) { inventory(true) })
                        dashboard.openIncidents?.let { add(Metric("Mis incidencias abiertas", it.toString(), R.drawable.ic_warning, Amber, incidents)) }
                    }
                }
                metrics.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { MetricCard(it, Modifier.weight(1f)) }
                    }
                }
                if (role != Role.WAREHOUSE) TrendChart(dashboard.trend, role == Role.SELLER)
                if (role != Role.SELLER) OrderDistribution(dashboard.statuses)
                if (dashboard.recent.isNotEmpty()) {
                    val activity = when (role) {
                        Role.ADMIN -> "Actividad reciente"
                        Role.SELLER -> "Mis pedidos recientes"
                        Role.WAREHOUSE -> "Pedidos de almacén"
                    }
                    SectionHeading(activity, "Ver pedidos") { orders(null, false) }
                    Panel(padding = 12.dp) {
                        dashboard.recent.take(4).forEachIndexed { index, item ->
                            if (index > 0) HorizontalDivider(color = Border.copy(alpha = 0.60f))
                            Surface(
                                onClick = { orderDetail(item.id) }, color = Color.Transparent,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconTile(R.drawable.ic_orders, item.status.tint, 35.dp)
                                    RowTitle(item.code, item.customer, Modifier.weight(1f))
                                    OrderStateBadge(item.status)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (role == Role.WAREHOUSE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickAccess("Escanear producto", "SKU y ubicación interna", R.drawable.ic_scan, Sky, scanner, Modifier.weight(1f))
                QuickAccess(stringResource(R.string.assistant_name), "Consulta operativa", R.drawable.ic_ai, Emerald, assistant, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DashboardHero(role: Role) {
    val (artwork, title, description) = when (role) {
        Role.ADMIN -> Triple(R.drawable.art_team, "Panel de administración", "Supervisa pedidos, inventario y asistencia.")
        Role.SELLER -> Triple(R.drawable.art_storefront, "Panel de ventas", "Consulta tus pedidos, cobros y entregas.")
        Role.WAREHOUSE -> Triple(R.drawable.warehouse_hero, "Panel de almacén", "Prepara tus pedidos y ubica productos.")
    }
    IllustratedSurface(artwork, minimumHeight = 176.dp) {
        Text(title, style = MaterialTheme.typography.headlineLarge, color = Snow)
        Text(description, color = Snow, style = MaterialTheme.typography.bodyMedium)
    }
}

private data class Metric(val label: String, val value: String, val icon: Int, val tint: Color, val open: () -> Unit)

@Composable
private fun MetricCard(metric: Metric, modifier: Modifier) {
    Panel(modifier.heightIn(min = 126.dp), onClick = metric.open, padding = 13.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconTile(metric.icon, metric.tint, 34.dp)
            Spacer(Modifier.weight(1f))
            Glyph(R.drawable.ic_up_right, modifier = Modifier.size(16.dp), tint = Mist)
        }
        Spacer(Modifier.height(5.dp))
        Text(metric.value, style = MaterialTheme.typography.headlineSmall)
        Text(metric.label, color = Mist, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun QuickAccess(label: String, text: String, icon: Int, color: Color, click: () -> Unit, modifier: Modifier) {
    Panel(modifier, onClick = click, padding = 13.dp) {
        IconTile(icon, color, 36.dp)
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(text, color = Mist, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TrendChart(points: List<TrendPoint>, personal: Boolean) {
    Panel {
        Text(if (personal) "Mis pedidos de los últimos 7 días" else "Pedidos de los últimos 7 días", style = MaterialTheme.typography.titleMedium)
        val total = points.sumOf { it.count }
        if (total == 0) {
            Text("Aún no hay pedidos en este periodo.", color = Mist, style = MaterialTheme.typography.bodySmall)
        } else {
            Text("$total pedidos registrados", color = Mist, style = MaterialTheme.typography.bodySmall)
            val max = points.maxOf { it.count }.coerceAtLeast(1)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                points.forEachIndexed { index, point ->
                    Column(
                        Modifier.weight(1f).semantics {
                            contentDescription = "${formatDay(point.date)}, ${point.count} pedidos"
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            Modifier.height(64.dp).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val barHeight by animateDpAsState((4f + 60f * point.count / max).dp, label = "altura del gráfico")
                            Box(
                                Modifier.fillMaxWidth(0.68f).height(barHeight)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (index == points.lastIndex) Emerald else Sky.copy(alpha = 0.65f)),
                            )
                        }
                        Text(point.date.takeLast(2), style = MaterialTheme.typography.labelSmall, color = Mist)
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderDistribution(statuses: Map<OrderStatus, Int>) {
    val counted = OrderStatus.entries.mapNotNull { status ->
        statuses[status]?.takeIf { it > 0 }?.let { status to it }
    }
    if (counted.isEmpty()) return
    Panel {
        Text("Pedidos por estado", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(11.dp))
        Row(
            Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            counted.forEach { (status, count) ->
                Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(status.tint))
            }
        }
        Spacer(Modifier.height(9.dp))
        counted.forEach { (status, count) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(status.artIcon, modifier = Modifier.size(16.dp), tint = status.tint)
                Spacer(Modifier.width(8.dp))
                Text(status.label, Modifier.weight(1f), color = Mist, style = MaterialTheme.typography.bodySmall)
                Text(count.toString(), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
