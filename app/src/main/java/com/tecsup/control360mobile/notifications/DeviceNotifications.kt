package com.tecsup.control360mobile.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tecsup.control360mobile.MainActivity
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.Notice

internal const val OPEN_INBOX = "com.tecsup.control360mobile.OPEN_INBOX"

internal class DeviceNotifications(private val context: Context) {
    private val appName = context.getString(R.string.app_name)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val compat = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannels(listOf(
            NotificationChannel(EVENTS, "Operaciones de $appName", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Cambios en pedidos, inventario y solicitudes de asistencia."
            },
            NotificationChannel(REST, "Pausas de trabajo", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Recordatorios de descanso que programes desde el perfil."
            },
        ))
    }

    fun allowed(): Boolean =
        compat.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

    @SuppressLint("MissingPermission")
    fun changes(items: List<Notice>) {
        if (!allowed() || !enabled(EVENTS) || items.isEmpty()) return
        val text = if (items.size == 1) {
            items.first().message
        } else {
            "Tienes ${items.size} actualizaciones."
        }
        compat.notify(INBOX_ID, builder(EVENTS, true)
            .setContentTitle("Novedades de $appName")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPublicVersion(builder(EVENTS, true)
                .setContentTitle(appName)
                .setContentText("Tienes nuevas actualizaciones.")
                .build())
            .build())
    }

    @SuppressLint("MissingPermission")
    fun rest() {
        if (!allowed() || !enabled(REST)) return
        compat.notify(REST_ID, builder(REST, false)
            .setContentTitle("Hora de una pausa")
            .setContentText("Terminó el tiempo de trabajo que programaste.")
            .build())
    }

    fun clear() {
        compat.cancel(INBOX_ID)
        compat.cancel(REST_ID)
    }

    fun eventsAllowed(): Boolean = allowed() && enabled(EVENTS)
    fun restAllowed(): Boolean = allowed() && enabled(REST)

    private fun enabled(id: String): Boolean =
        manager.getNotificationChannel(id)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun builder(channel: String, inbox: Boolean): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (inbox) intent.action = OPEN_INBOX
        val click = PendingIntent.getActivity(
            context, if (inbox) INBOX_ID else REST_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_brand)
            .setColor(0xFF23D69A.toInt())
            .setContentIntent(click)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    }

    private companion object {
        const val EVENTS = "control360.events"
        const val REST = "control360.rest"
        const val REST_ID = 36001
        const val INBOX_ID = 36002
    }
}
