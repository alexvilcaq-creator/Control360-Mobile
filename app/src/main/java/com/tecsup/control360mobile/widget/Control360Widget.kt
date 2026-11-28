package com.tecsup.control360mobile.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tecsup.control360mobile.Control360Application
import com.tecsup.control360mobile.MainActivity
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.WidgetSnapshot

internal class Control360Widget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val graph = (context.applicationContext as Control360Application).graph
        val session = graph.sessions.current
        val snapshot = session?.let { active ->
            graph.preferences.widget(active.scope)?.takeIf {
                graph.sessions.current === active && System.currentTimeMillis() - it.savedAt in 0..MAX_AGE
            }
        }
        provideContent { Summary(snapshot, session != null, session?.isDemo == true) }
    }

    @Composable
    private fun Summary(snapshot: WidgetSnapshot?, signedIn: Boolean, demo: Boolean) {
        Column(
            modifier = GlanceModifier.fillMaxSize().background(Color(0xFF102B40)).padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    ImageProvider(R.drawable.ic_brand), null, GlanceModifier.size(20.dp),
                    colorFilter = ColorFilter.tint(emphasis),
                )
                Spacer(GlanceModifier.width(8.dp))
                Text("Control360", style = TextStyle(color = white, fontWeight = FontWeight.Bold, fontSize = 16.sp))
            }
            Spacer(GlanceModifier.height(7.dp))
            if (snapshot == null) {
                Text(
                    if (signedIn) "Sin datos recientes · Abrir" else "Inicia sesión para ver el resumen",
                    style = TextStyle(color = muted, fontSize = 12.sp), maxLines = 2,
                )
            } else {
                Row {
                    Text("${snapshot.pending} pendientes", style = TextStyle(color = emphasis, fontSize = 14.sp))
                    Spacer(GlanceModifier.width(12.dp))
                    Text("${snapshot.low} alertas de stock", style = TextStyle(color = white, fontSize = 13.sp))
                }
                if (demo) Text("Demostración", style = TextStyle(color = muted, fontSize = 11.sp))
            }
        }
    }

    private companion object {
        const val MAX_AGE = 30L * 60 * 1000
        val emphasis = ColorProvider(Color(0xFF23D69A))
        val white = ColorProvider(Color(0xFFF5FAFF))
        val muted = ColorProvider(Color(0xFF91A7B7))
    }
}

class Control360WidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = Control360Widget()
}
