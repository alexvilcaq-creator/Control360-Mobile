package com.tecsup.control360mobile.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.ui.theme.*

@Composable
internal fun IllustratedHeader(
    title: String,
    subtitle: String,
    @DrawableRes artwork: Int,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    IllustratedSurface(artwork, modifier, if (compact) 112.dp else 148.dp) {
        IconTile(icon, Sky, if (compact) 32.dp else 39.dp, prominent = true)
        Text(title, color = Snow, style = MaterialTheme.typography.headlineMedium)
        Text(subtitle, color = Snow.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun IllustratedSurface(
    @DrawableRes artwork: Int,
    modifier: Modifier = Modifier,
    minimumHeight: Dp = 148.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        modifier.fillMaxWidth().heightIn(min = minimumHeight)
            .clip(shape).background(Navy).border(1.dp, Border.copy(alpha = .75f), shape),
        contentAlignment = Alignment.CenterStart,
    ) {
        AsyncImage(
            model = artwork, contentDescription = null, modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd,
        )
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Navy,
            .43f to Navy.copy(alpha = .97f),
            .69f to Navy.copy(alpha = .66f),
            1f to Navy.copy(alpha = .18f),
        )))
        Column(
            Modifier.fillMaxWidth(.78f).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
internal fun StateIllustration(@DrawableRes icon: Int, tint: Color) {
    val detail = when (icon) {
        R.drawable.ic_orders, R.drawable.ic_package -> R.drawable.ic_history
        R.drawable.ic_inventory -> R.drawable.ic_search
        R.drawable.ic_attendance, R.drawable.ic_history -> R.drawable.ic_calendar
        R.drawable.ic_location -> R.drawable.ic_home
        R.drawable.ic_warning, R.drawable.ic_cloud -> R.drawable.ic_cloud
        R.drawable.ic_ai -> R.drawable.ic_brand
        R.drawable.ic_notifications -> R.drawable.ic_check
        else -> R.drawable.ic_info
    }
    Box(
        Modifier.width(130.dp).height(73.dp)
            .clip(MaterialTheme.shapes.large)
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = .19f), tint.copy(alpha = .06f)))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val line = tint.copy(alpha = .16f)
            val grid = 12.dp.toPx()
            for (column in 1..10) {
                val x = column * grid
                drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = .6.dp.toPx())
            }
            for (row in 1..6) {
                val y = row * grid
                drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = .6.dp.toPx())
            }
            drawRoundRect(
                tint.copy(alpha = .28f),
                topLeft = Offset(size.width * .15f, size.height * .19f),
                size = Size(size.width * .53f, size.height * .61f),
                cornerRadius = CornerRadius(9.dp.toPx()),
                style = Stroke(1.dp.toPx()),
            )
            drawCircle(tint.copy(alpha = .55f), 2.dp.toPx(), Offset(size.width * .83f, size.height * .23f))
        }
        Glyph(
            icon, modifier = Modifier.align(Alignment.CenterStart).padding(start = 30.dp).size(30.dp),
            tint = tint,
        )
        Surface(
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 9.dp).size(30.dp),
            shape = CircleShape, color = PanelHigh,
        ) {
            Box(contentAlignment = Alignment.Center) { Glyph(detail, modifier = Modifier.size(16.dp), tint = tint) }
        }
    }
}

internal val OrderStatus.artIcon: Int
    get() = when (this) {
        OrderStatus.PENDING -> R.drawable.ic_attendance
        OrderStatus.ACCEPTED -> R.drawable.ic_check
        OrderStatus.PREPARING -> R.drawable.ic_work
        OrderStatus.READY, OrderStatus.DISPATCHING -> R.drawable.ic_orders
        OrderStatus.DELIVERED -> R.drawable.ic_package
        OrderStatus.CANCELING, OrderStatus.CANCELLED -> R.drawable.ic_clear
        OrderStatus.UNKNOWN -> R.drawable.ic_info
    }

@Composable
internal fun OrderStateBadge(status: OrderStatus) {
    val color by animateColorAsState(status.tint, label = "color del pedido")
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = .15f))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Glyph(status.artIcon, modifier = Modifier.size(14.dp), tint = color)
        Text(status.label, color = color, style = MaterialTheme.typography.labelSmall)
    }
}
