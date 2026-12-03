package com.tecsup.control360mobile.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.tecsup.control360mobile.data.repository.Access
import kotlinx.coroutines.flow.combine

internal class Control360Widget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val graph = (context.applicationContext as Control360Application).graph
        val summaries = combine(
            graph.sessions.access, graph.preferences.widgetSnapshots, graph.widgetRefresh,
        ) { access, saved, now ->
            val session = when (access) {
                is Access.Active -> access.session
                is Access.FirebaseActive -> access.session
                else -> null
            }
            val current = saved?.takeIf { it.scope == session?.scope && now - it.savedAt in 0..MAX_AGE }
            WidgetUi(current, session != null, session?.isDemo == true)
        }
        provideContent {
            val state by summaries.collectAsState(initial = WidgetUi())
            Summary(state.snapshot, state.signedIn, state.demo)
        }
    }

    private data class WidgetUi(
        val snapshot: WidgetSnapshot? = null,
        val signedIn: Boolean = false,
        val demo: Boolean = false,
    )

    @Composable
    private fun Summary(snapshot: WidgetSnapshot?, signedIn: Boolean, demo: Boolean) {
        Column(
            modifier = GlanceModifier.fillMaxSize().background(Color(0xFF102B40)).padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    ImageProvider(R.drawable.ic_vendia_mark), null, GlanceModifier.size(20.dp),
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(LocalContext.current.getString(R.string.app_name),
                    style = TextStyle(color = white, fontWeight = FontWeight.Bold, fontSize = 16.sp))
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

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        (context.applicationContext as Control360Application).graph.work.syncNow()
    }
}
