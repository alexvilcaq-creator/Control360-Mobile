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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.Dashboard
import com.tecsup.control360mobile.domain.OrderStatus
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
    orders: (OrderStatus?) -> Unit,
    inventory: (Boolean) -> Unit,
    attendance: () -> Unit,
    assistant: () -> Unit,
    orderDetail: (Long) -> Unit,
    workSites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ScreenColumn(modifier) {
        DashboardHero(session)
        WorkSitesLink(workSites)
        ContentPanel(content, refresh) { dashboard, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CacheNotice(cachedAt)
                SectionHeading("Resumen operativo", "Actualizar", refresh)
                MetricPair(
                    "Pedidos pendientes", dashboard.pending, R.drawable.ic_orders, Amber,
                    "En preparación", dashboard.preparing, R.drawable.ic_work, Sky,
                    { orders(OrderStatus.PENDING) }, { orders(OrderStatus.PREPARING) },
                )
                MetricPair(
                    "Productos activos", dashboard.products, R.drawable.ic_inventory, Emerald,
                    "Alertas de stock", dashboard.lowStock, R.drawable.ic_warning, Coral,
                    { inventory(false) }, { inventory(true) },
                )
                TrendChart(dashboard.trend)
                OrderDistribution(dashboard.statuses)
                if (dashboard.recent.isNotEmpty()) {
                    SectionHeading("Actividad reciente", "Ver pedidos") { orders(null) }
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
        SectionHeading("Accesos rápidos")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickAccess("Asistencia", "Jornada y solicitudes", R.drawable.ic_attendance, Sky, attendance, Modifier.weight(1f))
            QuickAccess("Control360 IA", "Análisis operativo", R.drawable.ic_ai, Emerald, assistant, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DashboardHero(session: Session) {
    val firstName = session.account.name.trim().substringBefore(' ')
    IllustratedSurface(R.drawable.warehouse_hero, minimumHeight = 176.dp) {
        Tag(if (session.isDemo) "Demostración" else session.account.role.label, Sky)
        Text("Hola, $firstName", style = MaterialTheme.typography.headlineLarge, color = Snow)
        Text(session.account.name, color = Snow, style = MaterialTheme.typography.titleSmall)
        if (session.isDemo) Text(session.account.role.label, color = Mist, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MetricPair(
    firstTitle: String, firstValue: Int, firstIcon: Int, firstTint: Color,
    secondTitle: String, secondValue: Int, secondIcon: Int, secondTint: Color,
    firstAction: () -> Unit, secondAction: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Metric(firstTitle, firstValue, firstIcon, firstTint, firstAction, Modifier.weight(1f))
        Metric(secondTitle, secondValue, secondIcon, secondTint, secondAction, Modifier.weight(1f))
    }
}

@Composable
private fun Metric(label: String, value: Int, icon: Int, tint: Color, action: () -> Unit, modifier: Modifier) {
    Panel(modifier.heightIn(min = 126.dp), onClick = action, padding = 13.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, 34.dp)
            Spacer(Modifier.weight(1f))
            Glyph(R.drawable.ic_up_right, modifier = Modifier.size(16.dp), tint = Mist)
        }
        Spacer(Modifier.height(5.dp))
        Text(value.toString(), style = MaterialTheme.typography.headlineLarge)
        Text(label, color = Mist, style = MaterialTheme.typography.labelMedium)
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
private fun TrendChart(points: List<TrendPoint>) {
    Panel {
        Text("Pedidos de los últimos 7 días", style = MaterialTheme.typography.titleMedium)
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
