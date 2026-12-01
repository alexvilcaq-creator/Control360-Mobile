package com.tecsup.control360mobile.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.WarehouseLocation
import com.tecsup.control360mobile.ui.theme.*
import kotlin.math.roundToInt

private val AisleTurquoise = Color(0xFF50DEDC)
private val ShelfOrange = Color(0xFFFFA84C)
private val CameraSaver = listSaver<WarehouseCamera, Float>(
    save = { listOf(it.zoom, it.origin.x, it.origin.y) },
    restore = { WarehouseCamera(it[0], Offset(it[1], it[2])) },
)

@Composable
internal fun WarehousePlan(
    locations: List<WarehouseLocation>,
    selectedId: Long?,
    focusRequest: Int,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val plan = remember(locations) { WarehousePlanLayout(locations) }
    var storedCamera by rememberSaveable(stateSaver = CameraSaver) { mutableStateOf(WarehouseCamera()) }
    var appliedFocus by rememberSaveable { mutableIntStateOf(-1) }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = 545.dp).fillMaxWidth()) {
            val height = (maxWidth * 1.24f).coerceIn(296.dp, 615.dp)
            val viewport = Size(maxWidth.value.coerceAtLeast(1f), height.value)
            val density = LocalDensity.current.density
            val camera = storedCamera.clamp(plan, viewport)
            val scale = camera.scale(plan, viewport)
            val visible = camera.visibleBounds(plan, viewport)
            val rooms = remember(plan) { operations(plan.areaTop, plan.width) }

            fun move(zoom: Float, delta: Offset = Offset.Zero) {
                storedCamera = storedCamera.clamp(plan, viewport).move(plan, viewport, zoom, delta, viewport.center)
            }

            LaunchedEffect(plan, focusRequest, selectedId) {
                if (appliedFocus == focusRequest) return@LaunchedEffect
                val shelf = plan.zones.asSequence().flatMap { it.shelves.asSequence() }.firstOrNull { it.location.id == selectedId }
                if (shelf != null) storedCamera = camera.focus(plan, viewport, shelf.bounds.center)
                appliedFocus = focusRequest
            }

            val transform = rememberTransformableState { zoom, pan, _ -> move(zoom, pan / density) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Plano esquemático", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton({ move(1f / 1.3f) }, enabled = camera.zoom > 1f) {
                        Glyph(R.drawable.ic_zoom_out, "Alejar plano", tint = if (camera.zoom > 1f) Sky else Mist)
                    }
                    IconButton({ move(1.3f) }, enabled = camera.zoom < 3f) {
                        Glyph(R.drawable.ic_zoom_in, "Acercar plano", tint = if (camera.zoom < 3f) Sky else Mist)
                    }
                    IconButton({ storedCamera = WarehouseCamera() }) {
                        Glyph(R.drawable.ic_map, "Restablecer plano", tint = Sky)
                    }
                }
                val shape = MaterialTheme.shapes.large
                Surface(shape = shape, border = BorderStroke(1.dp, AisleTurquoise.copy(alpha = .45f)), color = Navy) {
                    Box(
                        Modifier.fillMaxWidth().height(height).clip(shape)
                            .semantics {
                                contentDescription = "Plano interactivo del almacén"
                                stateDescription = "Zoom ${(camera.zoom * 100).roundToInt()} por ciento"
                            }
                            .transformable(transform, canPan = { delta ->
                                camera.move(plan, viewport, 1f, delta / density, viewport.center).origin != camera.origin
                            }),
                    ) {
                        PlanDrawing(plan, rooms, camera, scale, Modifier.matchParentSize())
                        plan.zones.forEach { zone ->
                            if (zone.bounds.overlaps(visible)) {
                                val label = Rect(zone.bounds.left + 9f, zone.bounds.top + 4f, zone.bounds.right - 9f, zone.bounds.top + 34f)
                                Box(Modifier.planPosition(label, camera, scale), contentAlignment = Alignment.Center) {
                                    Text("Zona ${zone.name}", color = AisleTurquoise, style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                zone.shelves.forEach { shelf ->
                                    if (shelf.bounds.overlaps(visible)) key(shelf.location.id) {
                                        ShelfTile(shelf.location, selectedId == shelf.location.id, { onSelect(shelf.location.id) },
                                            Modifier.planPosition(shelf.bounds, camera, scale))
                                    }
                                }
                            }
                        }
                        rooms.forEach { room ->
                            if (room.bounds.overlaps(visible)) {
                                Column(
                                    Modifier.planPosition(room.bounds, camera, scale).padding(horizontal = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (room.icon != null) Glyph(room.icon, modifier = Modifier.size(17.dp), tint = AisleTurquoise)
                                    Text(room.title, color = Snow, fontSize = 14.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MapLegend("Estante", AisleTurquoise)
                    MapLegend("Seleccionado", ShelfOrange)
                }
            }
        }
    }
}

private fun Modifier.planPosition(bounds: Rect, camera: WarehouseCamera, factor: Float): Modifier =
    offset {
        val corner = camera.origin + bounds.topLeft * factor
        IntOffset(corner.x.dp.roundToPx(), corner.y.dp.roundToPx())
    }.requiredSize(bounds.width.dp, bounds.height.dp).graphicsLayer {
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = factor
        scaleY = factor
    }

@Composable
private fun ShelfTile(location: WarehouseLocation, selected: Boolean, select: () -> Unit, modifier: Modifier) {
    val tint by animateColorAsState(if (selected) ShelfOrange else AisleTurquoise, label = "estante")
    val shape = RoundedCornerShape(8.dp)
    Surface(
        modifier.clip(shape).selectable(selected, role = Role.Button, onClick = select)
            .semantics { contentDescription = location.label },
        shape = shape, color = tint.copy(alpha = if (selected) .20f else .09f), border = BorderStroke(if (selected) 2.dp else 1.dp, tint),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                for (slot in 1..3) {
                    val x = size.width * slot / 4
                    drawLine(tint.copy(alpha = .28f), Offset(x, 4.dp.toPx()), Offset(x, size.height - 4.dp.toPx()), 1.dp.toPx())
                }
            }
            Column(
                Modifier.clip(MaterialTheme.shapes.small).background(Navy).padding(horizontal = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(location.aisleCode, style = MaterialTheme.typography.titleSmall, color = if (selected) tint else Snow,
                    overflow = TextOverflow.Ellipsis, maxLines = 1)
                Text(location.shelf, style = MaterialTheme.typography.labelSmall, color = tint,
                    overflow = TextOverflow.Ellipsis, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MapLegend(label: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(9.dp).background(tint, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Mist)
    }
}

private data class PlanArea(val title: String, val bounds: Rect, val icon: Int? = null)

private fun operations(top: Float, width: Float) = listOf(
    PlanArea("Recepción", Rect(15f, top, 120f, top + 67f), R.drawable.ic_inbox),
    PlanArea("Preparación\nde pedidos", Rect(131f, top, width - 131f, top + 67f), R.drawable.ic_work),
    PlanArea("Despacho", Rect(width - 120f, top, width - 15f, top + 67f), R.drawable.ic_package),
    PlanArea("Entrada principal", Rect(width / 2 - 70f, top + 77f, width / 2 + 70f, top + 106f)),
)

@Composable
private fun PlanDrawing(plan: WarehousePlanLayout, rooms: List<PlanArea>, camera: WarehouseCamera, scale: Float, modifier: Modifier) {
    Canvas(modifier) {
        val unit = density
        val rail = AisleTurquoise.copy(alpha = .43f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 4 * unit))
        withTransform({
            translate(camera.origin.x * unit, camera.origin.y * unit)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            val centerX = plan.width * unit / 2
            drawLine(rail, Offset(centerX, 13 * unit), Offset(centerX, plan.height * unit - 12 * unit), unit, pathEffect = dash)
            plan.clearances.forEach { y ->
                drawLine(rail, Offset(16 * unit, y * unit), Offset((plan.width - 16) * unit, y * unit), unit, pathEffect = dash)
            }
            val edges = plan.zones.map { it.bounds } + rooms.map { it.bounds }
            edges.forEach { bounds ->
                val edgeSize = Size(bounds.width * unit, bounds.height * unit)
                val corner = CornerRadius(11 * unit)
                drawRoundRect(Petrol, bounds.topLeft * unit, edgeSize, corner)
                drawRoundRect(rail, bounds.topLeft * unit, edgeSize, corner, style = Stroke(1.3f * unit))
            }
        }
    }
}
