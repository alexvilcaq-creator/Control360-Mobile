package com.tecsup.control360mobile.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.RequestStatus
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun Glyph(
    @DrawableRes icon: Int,
    description: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = Icon(painterResource(icon), description, modifier.size(22.dp), tint)

@Composable
internal fun IconTile(
    @DrawableRes icon: Int,
    tint: Color = Emerald,
    size: Dp = 42.dp,
    prominent: Boolean = false,
) {
    val corner by animateDpAsState(if (prominent) 16.dp else 12.dp, label = "icon corner")
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner)).background(tint.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, modifier = Modifier.size(size * 0.50f), tint = tint)
    }
}

@Composable
internal fun BrandMark(size: Dp = 42.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Emerald),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(R.drawable.ic_brand, modifier = Modifier.size(size * 0.62f), tint = Navy)
    }
}

@Composable
internal fun Panel(
    modifier: Modifier = Modifier,
    color: Color = Petrol,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val contents: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(padding), content = content)
    }
    if (onClick == null) {
        Surface(modifier, shape, color, border = BorderStroke(1.dp, Border.copy(alpha = 0.65f)), content = contents)
    } else {
        Surface(
            onClick = onClick, modifier = modifier, shape = shape, color = color,
            border = BorderStroke(1.dp, Border.copy(alpha = 0.65f)), content = contents,
        )
    }
}

@Composable
internal fun Tag(text: String, tint: Color = Emerald, dot: Boolean = true) {
    val color by animateColorAsState(tint, label = "status color")
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (dot) Box(Modifier.size(5.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

internal val OrderStatus.tint: Color get() = when (this) {
    OrderStatus.PENDING -> Amber
    OrderStatus.ACCEPTED -> Lilac
    OrderStatus.PREPARING -> Sky
    OrderStatus.READY, OrderStatus.DELIVERED -> Emerald
    OrderStatus.CANCELLED -> Coral
    OrderStatus.UNKNOWN -> Mist
}

internal val RequestStatus.tint: Color get() = when (this) {
    RequestStatus.PENDING -> Amber
    RequestStatus.APPROVED -> Emerald
    RequestStatus.REJECTED -> Coral
}

@Composable
internal fun SectionHeading(title: String, action: String? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (action != null && onClick != null) {
            TextButton(onClick = onClick, contentPadding = PaddingValues(start = 8.dp, end = 0.dp)) {
                Text(action)
                Glyph(R.drawable.ic_next, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
internal fun PageTitle(title: String, supporting: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        if (supporting != null) Text(supporting, color = Mist, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ScreenColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 760.dp).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
internal fun SearchBox(value: String, onChange: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value, { onChange(it.take(100)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        placeholder = { Text(hint, color = Mist) },
        leadingIcon = { Glyph(R.drawable.ic_search, tint = Sky) },
        trailingIcon = if (value.isNotEmpty()) {
            { IconButton(onClick = { onChange("") }) { Glyph(R.drawable.ic_clear, "Limpiar búsqueda") } }
        } else null,
    )
}

@Composable
internal fun FilterRow(content: @Composable RowScope.() -> Unit) =
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )

@Composable
internal fun SelectFilter(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(text, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Emerald.copy(alpha = 0.16f), selectedLabelColor = Emerald,
            labelColor = Mist,
        ),
        shape = RoundedCornerShape(25.dp),
    )
}

@Composable
internal fun InfoLine(
    text: String,
    icon: Int = R.drawable.ic_info,
    tint: Color = Sky,
) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(tint.copy(alpha = 0.08f))
            .border(1.dp, tint.copy(alpha = 0.20f), MaterialTheme.shapes.medium).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, modifier = Modifier.size(18.dp), tint = tint)
        Text(text, style = MaterialTheme.typography.bodySmall, color = Snow)
    }
}

@Composable
internal fun StatePanel(
    title: String,
    text: String,
    icon: Int = R.drawable.ic_inbox,
    tint: Color = Sky,
    action: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Panel(padding = 22.dp) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StateIllustration(icon, tint)
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(text, color = Mist, style = MaterialTheme.typography.bodyMedium)
            if (action != null && onClick != null) OutlinedButton(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
internal fun <T> ContentPanel(
    state: Content<T>,
    retry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T, Long?) -> Unit,
) {
    AnimatedContent(
        targetState = state,
        modifier = modifier.fillMaxWidth(),
        contentKey = { value -> when (value) {
            is Content.Loading -> "loading"
            is Content.Ready -> "ready"
            is Content.Failed -> "error"
        } },
        label = "content loading success error",
    ) { current ->
        when (current) {
            Content.Loading -> LoadingPanel()
            is Content.Failed -> StatePanel(
                "No se pudo cargar", current.message, R.drawable.ic_warning, Amber, "Reintentar", retry,
            )
            is Content.Ready -> content(current.data, current.cachedAt)
        }
    }
}

@Composable
private fun LoadingPanel() {
    val transition = rememberInfiniteTransition(label = "indicador de carga")
    val alpha by transition.animateFloat(
        initialValue = .45f,
        targetValue = .86f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "pulso de carga",
    )
    Panel(padding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
                Text("Cargando…", color = Mist, style = MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.fillMaxWidth(.9f).height(12.dp).background(PanelHigh.copy(alpha = alpha), CircleShape))
            Box(Modifier.fillMaxWidth(.58f).height(12.dp).background(PanelHigh.copy(alpha = alpha), CircleShape))
        }
    }
}

@Composable
internal fun CacheNotice(cachedAt: Long?) {
    if (cachedAt != null) {
        InfoLine(
            "Copia guardada · ${formatDate(Instant.ofEpochMilli(cachedAt).toString())}. Acciones deshabilitadas.",
            icon = R.drawable.ic_cloud, tint = Amber,
        )
    }
}

@Composable
internal fun PrimaryButton(
    title: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, busy: Boolean = false, icon: Int? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .972f else 1f, label = "presión del botón")
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 50.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        enabled = enabled && !busy,
        interactionSource = interaction,
        shape = MaterialTheme.shapes.medium,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = Emerald)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Glyph(icon, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(title)
    }
}

@Composable
internal fun DataRow(label: String, value: String, icon: Int? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Glyph(icon, modifier = Modifier.size(17.dp), tint = Sky)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Mist)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun Avatar(name: String, size: Dp = 40.dp) {
    val initials = name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull() }
        .joinToString("").uppercase(Locale.ROOT)
    Box(
        Modifier.size(size).clip(CircleShape).background(Sky.copy(alpha = 0.16f))
            .border(1.dp, Sky.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials.ifBlank { "C" }, color = Sky, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun RowTitle(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Mist, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MoreButton(hasMore: Boolean, loading: Boolean, error: String?, onClick: () -> Unit) {
    if (error != null) InfoLine(error, tint = Amber)
    if (hasMore) {
        OutlinedButton(onClick, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "Cargando…" else if (error != null) "Reintentar" else "Ver más")
        }
    }
}

private val businessZone = ZoneId.of("America/Bogota")
private val spanish = Locale.forLanguageTag("es-PE")
private val dateFormat = DateTimeFormatter.ofPattern("d MMM · HH:mm", spanish)
private val dayFormat = DateTimeFormatter.ofPattern("d MMM yyyy", spanish)

internal fun formatDate(value: String): String = runCatching {
    OffsetDateTime.parse(value).atZoneSameInstant(businessZone).format(dateFormat)
}.getOrDefault(value)

internal fun formatDay(value: String): String = runCatching {
    LocalDate.parse(value).format(dayFormat)
}.getOrDefault(value)

internal fun money(value: String): String = runCatching {
    NumberFormat.getCurrencyInstance(spanish).format(BigDecimal(value))
}.getOrDefault(value)
