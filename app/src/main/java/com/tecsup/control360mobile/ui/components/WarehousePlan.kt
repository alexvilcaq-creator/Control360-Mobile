package com.tecsup.control360mobile.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.WarehouseLocation
import com.tecsup.control360mobile.ui.theme.*
import kotlin.math.roundToInt

private val PlanCyan = Color(0xFF3BE6E9)
private val PlanOrange = Color(0xFFFFA24D)
private val PlanBlue = Color(0xFF10253C)
private val PlanLabel = Color(0xFF081D32)
private val CameraSaver = listSaver<WarehouseCamera, Float>(
    save = { listOf(it.zoom, it.origin.x, it.origin.y) },
    restore = { WarehouseCamera(it[0], Offset(it[1], it[2])) },
)

@Composable
internal fun WarehousePlan(
    plan: WarehousePlanLayout,
    selected: WarehouseLocation?,
    focusRequest: Int,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var storedCamera by rememberSaveable(stateSaver = CameraSaver) { mutableStateOf(WarehouseCamera()) }
    var appliedFocus by rememberSaveable { mutableIntStateOf(0) }
    var preferredRack by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerRack by rememberSaveable { mutableStateOf<String?>(null) }

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            val height = (maxWidth * (plan.height / plan.width)).coerceAtMost(610.dp)
            val viewport = Size(maxWidth.value.coerceAtLeast(1f), height.value.coerceAtLeast(1f))
            val density = LocalDensity.current.density
            val camera = storedCamera.clamp(plan, viewport)
            val factor = camera.scale(plan, viewport)
            val visible = camera.visibleBounds(plan, viewport)
            val highlighted = plan.rackFor(selected?.id, preferredRack)

            fun move(zoom: Float, delta: Offset = Offset.Zero) {
                storedCamera = storedCamera.clamp(plan, viewport).move(plan, viewport, zoom, delta, viewport.center)
            }

            fun select(rack: PlanRack, location: WarehouseLocation) {
                preferredRack = rack.key
                pickerRack = null
                onSelect(location.id)
            }

            LaunchedEffect(plan, focusRequest, selected?.id) {
                if (appliedFocus != focusRequest && selected != null) {
                    preferredRack = null
                    plan.rackFor(selected.id)?.let { rack -> storedCamera = camera.focus(plan, viewport, rack.bounds.center) }
                    appliedFocus = focusRequest
                }
            }

            Column {
                Row(
                    Modifier.fillMaxWidth().height(42.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                Box(
                    Modifier.fillMaxWidth().height(height).clip(MaterialTheme.shapes.large)
                        .semantics {
                            contentDescription = "Plano interactivo del almacén"
                            stateDescription = "Zoom ${(camera.zoom * 100).roundToInt()} por ciento"
                        }
                        .warehouseGestures(plan, viewport, density, { storedCamera }) { storedCamera = it },
                ) {
                    PlanDrawing(plan, camera, factor, Modifier.matchParentSize())
                    PlanText("Plano del almacén", Rect(100f, 5f, 314f, 43f), camera, factor, PlanCyan, 21)
                    PlanLegend(Modifier.planPosition(Rect(313f, 4f, 416f, 55f), camera, factor))
                    plan.zones.forEach { zone ->
                        if (zone.bounds.overlaps(visible)) {
                            val label = Rect(zone.bounds.left, zone.bounds.top + 3f, zone.bounds.right, zone.bounds.top + 27f)
                            PlanText("ZONA ${zone.name}", label, camera, factor, PlanCyan, 15)
                            zone.racks.forEach { rack ->
                                if (rack.bounds.overlaps(visible)) key(rack.key) {
                                    RackTile(
                                        rack, selected.takeIf { highlighted?.key == rack.key },
                                        onClick = {
                                            val location = rack.locations.singleOrNull()
                                            if (location != null) select(rack, location) else pickerRack = rack.key
                                        },
                                        modifier = Modifier.planPosition(rack.bounds, camera, factor),
                                    )
                                }
                            }
                        }
                    }
                    Glyph(
                        R.drawable.ic_packing_station,
                        modifier = Modifier.planPosition(Rect(159f, 336f, 216f, 376f), camera, factor),
                        tint = PlanCyan,
                    )
                    PlanText("Preparación de pedidos", Rect(91f, 373f, 280f, 395f), camera, factor, Snow, 11)
                    PlanText("Despacho\ny entregas", Rect(301f, 384f, 388f, 432f), camera, factor, Snow, 11)
                    PlanText("Recepción", plan.receiving, camera, factor, Snow, 11)
                    PlanText("Entrada principal", Rect(130f, 485f, 285f, 504f), camera, factor, Snow, 11)
                }
            }

            plan.rack(pickerRack)?.let { rack ->
                AlertDialog(
                    onDismissRequest = { pickerRack = null },
                    title = { Text("Estantes del pasillo ${rack.aisle}") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(rack.locations, key = { it.id }) { location ->
                                TextButton(
                                    onClick = { select(rack, location) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(location.label, modifier = Modifier.fillMaxWidth()) }
                            }
                        }
                    },
                    confirmButton = { TextButton({ pickerRack = null }) { Text("Cerrar") } },
                )
            }
        }
    }
}

private fun Modifier.warehouseGestures(
    plan: WarehousePlanLayout,
    viewport: Size,
    density: Float,
    currentCamera: () -> WarehouseCamera,
    onTransform: (WarehouseCamera) -> Unit,
): Modifier = pointerInput(plan, viewport, density) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var dragging = false
        var drag = Offset.Zero
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val camera = currentCamera().clamp(plan, viewport)
            val pan = event.calculatePan()
            if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                // Capture pinch even when the entire plan fits and cannot be dragged yet.
                val pivot = event.calculateCentroid(useCurrent = false) / density
                onTransform(camera.move(plan, viewport, event.calculateZoom(), pan / density, pivot))
                dragging = true
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            } else if (camera.zoom > 1f) {
                drag += pan
                if (dragging || drag.getDistance() > viewConfiguration.touchSlop) {
                    val next = camera.move(plan, viewport, 1f, (if (dragging) pan else drag) / density, viewport.center)
                    if (next != camera) {
                        onTransform(next)
                        dragging = true
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    drag = Offset.Zero
                }
            }
        } while (event.changes.any { it.pressed })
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
private fun PlanText(title: String, bounds: Rect, camera: WarehouseCamera, factor: Float, color: Color, fontSize: Int) {
    Box(Modifier.planPosition(bounds, camera, factor), contentAlignment = Alignment.Center) {
        Text(title, color = color, fontSize = fontSize.sp, lineHeight = (fontSize + 1).sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RackTile(rack: PlanRack, selected: WarehouseLocation?, onClick: () -> Unit, modifier: Modifier) {
    val enabled = rack.locations.isNotEmpty()
    val isSelected = selected != null
    val tint by animateColorAsState(
        if (isSelected) PlanOrange else PlanCyan.copy(alpha = if (enabled) 1f else .56f),
        label = "color del estante",
    )
    val description = selected?.label ?: if (enabled) rack.description else "${rack.description}, sin estantes registrados"
    Box(
        modifier.selectable(isSelected, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val inset = 1.6.dp.toPx()
            val stroke = 1.2.dp.toPx()
            val corner = CornerRadius(2.dp.toPx())
            if (isSelected) {
                for (halo in 9 downTo 3 step 3) {
                    drawRoundRect(tint.copy(alpha = .10f), cornerRadius = corner, style = Stroke(halo.dp.toPx()))
                }
            }
            drawRoundRect(tint.copy(alpha = if (isSelected) .26f else .12f), cornerRadius = corner)
            drawRoundRect(tint, cornerRadius = corner, style = Stroke(if (isSelected) 1.8.dp.toPx() else stroke))
            val slotWidth = (size.width - inset * 2) / 6f
            repeat(6) { slot ->
                val left = inset + slot * slotWidth
                val slotSize = Size(slotWidth - stroke, size.height - 2 * inset)
                drawRect(tint.copy(alpha = if (isSelected) .38f else .22f), Offset(left, inset), slotSize)
                drawRect(tint.copy(alpha = .76f), Offset(left, inset), slotSize, style = Stroke(stroke * .55f))
            }
        }
        Text(
            rack.aisle, Modifier.background(PlanLabel, RoundedCornerShape(2.dp)).padding(horizontal = 3.dp, vertical = 1.dp),
            color = if (isSelected) tint else Snow.copy(alpha = if (enabled) 1f else .66f),
            fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }
}

@Composable
private fun PlanLegend(modifier: Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Column(
        modifier.clip(shape).background(Color(0xED225363)).border(.7.dp, PlanCyan.copy(alpha = .6f), shape)
            .padding(start = 6.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        LegendEntry("Estantes", PlanCyan)
        LegendEntry("Pasillos", PlanCyan, pathway = true)
        LegendEntry("Seleccionado", PlanOrange)
    }
}

@Composable
private fun LegendEntry(title: String, tint: Color, pathway: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(15.dp, 10.dp)) {
            if (pathway) {
                drawLine(tint, Offset(0f, center.y), Offset(size.width - 2.dp.toPx(), center.y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
                arrowhead(Offset(size.width, center.y), Offset(1f, 0f), 5.dp.toPx(), tint)
            } else {
                val outline = .6.dp.toPx()
                drawRect(tint.copy(alpha = .27f))
                drawRect(tint, style = Stroke(outline))
                for (slot in 1..2) drawLine(tint, Offset(size.width * slot / 3, 0f), Offset(size.width * slot / 3, size.height), outline)
            }
        }
        Text(title, color = Snow, fontSize = 8.5.sp, lineHeight = 10.sp, maxLines = 1)
    }
}

@Composable
private fun PlanDrawing(plan: WarehousePlanLayout, camera: WarehouseCamera, factor: Float, modifier: Modifier) {
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0D2238), PlanBlue, Color(0xFF0C2137))))
        val unit = density
        withTransform({
            translate(camera.origin.x * unit, camera.origin.y * unit)
            scale(factor * unit, factor * unit, pivot = Offset.Zero)
        }) {
            val wall = plan.walls
            val rail = PlanCyan.copy(alpha = .73f)
            val corridor = PathEffect.dashPathEffect(floatArrayOf(3f, 3f))
            drawPath(Path().apply {
                moveTo(165f, wall.bottom)
                lineTo(wall.left, wall.bottom)
                lineTo(wall.left, wall.top)
                lineTo(wall.right, wall.top)
                lineTo(wall.right, wall.bottom)
                lineTo(250f, wall.bottom)
                lineTo(250f, 451f)
                lineTo(165f, 451f)
                close()
            }, rail, style = Stroke(3.2f, cap = StrokeCap.Round))
            route(listOf(Offset(196f, 116f), Offset(207f, 116f), Offset(207f, 322f)), rail, corridor)
            drawLine(rail, Offset(207f, 116f), Offset(218f, 116f), 1.2f, pathEffect = corridor)
            arrowhead(Offset(219f, 116f), Offset(1f, 0f), 5f, rail)
            route(listOf(Offset(36f, 200f), Offset(36f, 189f), Offset(378f, 189f), Offset(378f, 178f)), rail, corridor)
            route(listOf(Offset(207f, 322f), Offset(344f, 322f), Offset(344f, 330f)), rail, corridor)
            arrowhead(Offset(344f, 332f), Offset(0f, 1f), 5f, rail)
            route(listOf(Offset(207f, 322f), Offset(70f, 322f), Offset(70f, 414f), Offset(207f, 414f), Offset(207f, 437f)), rail, corridor)
            arrowhead(Offset(207f, 440f), Offset(0f, 1f), 5f, rail)

            for (zone in plan.zones) {
                area(zone.bounds)
                val y = (zone.racks.first().bounds.bottom + zone.racks.last().bounds.top) / 2f
                val end = Offset(zone.bounds.right - 13f, y)
                drawLine(rail, Offset(zone.bounds.left + 12f, y), end - Offset(3f, 0f), 1.15f, pathEffect = corridor)
                arrowhead(end, Offset(1f, 0f), 5f, rail)
            }
            area(plan.packing)
            area(plan.dispatch)
            area(plan.receiving)
            packingStation(Offset(102f, 345f), scanner = true)
            packingStation(Offset(232f, 345f), scanner = false)
            pallet(Offset(326f, 343f))
            pallet(Offset(356f, 343f))
            delivery(Offset(339f, 437f))
            crate(Offset(309f, 453f), 9f)
            crate(Offset(319f, 453f), 9f)
            crate(Offset(314f, 443f), 9f)
            val entrance = Offset(207f, 460f)
            val entranceMark = Color(0xFFCCF6F7)
            drawRect(entranceMark, entrance + Offset(-3.6f, 8f), Size(7.2f, 15f))
            arrowhead(entrance, Offset(0f, -1f), 13f, entranceMark)
        }
    }
}

private fun DrawScope.area(bounds: Rect) {
    drawRoundRect(PlanBlue, bounds.topLeft, bounds.size, CornerRadius(6f))
    drawRoundRect(PlanCyan, bounds.topLeft, bounds.size, CornerRadius(6f), style = Stroke(1.5f))
}

private fun DrawScope.route(points: List<Offset>, tint: Color, dash: PathEffect) {
    drawPath(Path().apply {
        moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }, tint, style = Stroke(1.15f, pathEffect = dash))
}

private fun DrawScope.arrowhead(tip: Offset, direction: Offset, length: Float, tint: Color) {
    val base = tip - direction * length
    val edge = Offset(-direction.y, direction.x) * (length * .63f)
    drawPath(Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(base.x + edge.x, base.y + edge.y)
        lineTo(base.x - edge.x, base.y - edge.y)
        close()
    }, tint)
}

private fun DrawScope.crate(at: Offset, edge: Float) {
    drawRect(PlanCyan, at, Size(edge, edge), style = Stroke(1f))
    drawRect(PlanCyan, at + Offset(edge * .4f, 0f), Size(edge * .2f, edge * .4f), style = Stroke(.7f))
}

private fun DrawScope.packingStation(at: Offset, scanner: Boolean) {
    val counter = at + Offset(0f, 9f)
    drawRect(PlanCyan, counter, Size(41f, 3f), style = Stroke(1f))
    for (x in listOf(3f, 36f)) drawRect(PlanCyan, counter + Offset(x, 3f), Size(2f, 14f), style = Stroke(1f))
    crate(at + Offset(5f, 0f), 9f)
    if (scanner) {
        drawRoundRect(PlanCyan, at + Offset(25f, -2f), Size(10f, 4f), CornerRadius(1f), style = Stroke(1f))
        drawLine(PlanCyan, at + Offset(30f, 2f), at + Offset(32f, 9f), 1f)
    } else {
        val bag = Rect(at + Offset(26f, 4f), Size(7f, 5f))
        drawRoundRect(PlanCyan, bag.topLeft, bag.size, CornerRadius(1.5f), style = Stroke(1f))
        drawLine(PlanCyan, at + Offset(29f, 4f), at + Offset(27f, -2f), 1f)
        drawLine(PlanCyan, at + Offset(30f, 4f), at + Offset(32f, -2f), 1f)
        drawLine(PlanCyan, at + Offset(27f, -2f), at + Offset(32f, -2f), 1f)
    }
}

private fun DrawScope.pallet(at: Offset) {
    val tint = PlanCyan.copy(alpha = .62f)
    for (row in 0..4) drawRect(tint, at + Offset(0f, row * 4.8f), Size(24f, 2.3f))
    for (column in 1..3) drawRect(tint, at + Offset(column * 5.7f, -1f), Size(1.5f, 23f))
}

private fun DrawScope.delivery(at: Offset) {
    drawRoundRect(PlanCyan, at, Size(27f, 23f), CornerRadius(1.5f), style = Stroke(1.2f))
    route(
        listOf(at + Offset(27f, 5f), at + Offset(33f, 5f), at + Offset(41f, 14f),
            at + Offset(41f, 23f), at + Offset(27f, 23f)),
        PlanCyan, PathEffect.cornerPathEffect(1f),
    )
    for (x in listOf(8f, 34f)) {
        val wheel = at + Offset(x, 23f)
        drawCircle(PlanBlue, 3.6f, wheel)
        drawCircle(PlanCyan, 3.6f, wheel, style = Stroke(1.15f))
    }
}
