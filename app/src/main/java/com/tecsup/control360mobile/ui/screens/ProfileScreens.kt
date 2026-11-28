package com.tecsup.control360mobile.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.EXTRA_APP_PACKAGE
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.domain.Recent
import com.tecsup.control360mobile.domain.RecentKind
import com.tecsup.control360mobile.domain.Session
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.ProfileViewModel

@Composable
internal fun ProfileScreen(
    session: Session,
    model: ProfileViewModel,
    onRecent: (Recent) -> Unit,
    onSettings: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val recent by model.recent.collectAsStateWithLifecycle()
    var closeSession by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(modifier) {
        PageTitle("Mi perfil")
        Panel(color = PanelHigh) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Avatar(session.account.name, 53.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(session.account.name, style = MaterialTheme.typography.titleLarge)
                    Text(session.account.username, style = MaterialTheme.typography.bodySmall, color = Mist)
                }
            }
            Spacer(Modifier.height(10.dp))
            Tag(session.account.role.label, Sky, dot = false)
            Spacer(Modifier.height(9.dp))
            Text(
                if (session.isDemo) "Sesión de demostración" else session.server.orEmpty(),
                color = Mist, style = MaterialTheme.typography.bodySmall,
            )
        }
        Panel(onClick = onSettings) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(R.drawable.ic_settings, Sky)
                RowTitle("Ajustes", "Avisos, pausas y servicios", Modifier.weight(1f))
                Glyph(R.drawable.ic_next, tint = Mist)
            }
        }
        SectionHeading("Consultas recientes")
        ContentPanel(recent, model::refresh) { items, _ ->
            if (items.isEmpty()) {
                StatePanel("Sin consultas", "Las fichas de pedidos y productos que abras aparecerán aquí.", R.drawable.ic_history)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { entry ->
                        Panel(onClick = { onRecent(entry) }, padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val order = entry.kind == RecentKind.ORDER
                                IconTile(if (order) R.drawable.ic_orders else R.drawable.ic_inventory, Sky, 36.dp)
                                RowTitle(entry.title, if (order) "Pedido" else "Producto", Modifier.weight(1f))
                                Glyph(R.drawable.ic_next, tint = Mist)
                            }
                        }
                    }
                }
            }
        }
        OutlinedButton({ closeSession = true }, Modifier.fillMaxWidth()) {
            Glyph(R.drawable.ic_logout, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Cerrar sesión")
        }
    }
    if (closeSession) {
        AlertDialog(
            onDismissRequest = { closeSession = false },
            title = { Text("Cerrar sesión") },
            text = { Text("Se eliminarán las consultas y copias guardadas en este dispositivo.") },
            confirmButton = { TextButton({ closeSession = false; onLogout() }) { Text("Cerrar sesión") } },
            dismissButton = { TextButton({ closeSession = false }) { Text("Volver") } },
        )
    }
}

private enum class PermissionAction { ALERTS, BREAK }

@Composable
internal fun SettingsScreen(
    session: Session,
    settings: Settings,
    model: ProfileViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheduled by model.breakScheduled.collectAsStateWithLifecycle()
    val status by model.status.collectAsStateWithLifecycle()
    var intent by rememberSaveable { mutableStateOf<PermissionAction?>(null) }
    var warning by remember { mutableStateOf(false) }
    var assistant by rememberSaveable(settings.assistantPath) { mutableStateOf(settings.assistantPath) }
    var push by rememberSaveable(settings.pushPath) { mutableStateOf(settings.pushPath) }
    var showFirebase by rememberSaveable { mutableStateOf(settings.pushPath.isNotBlank()) }
    val whenAllowed: (PermissionAction) -> Unit = { operation ->
        when (operation) {
            PermissionAction.ALERTS -> model.alerts(true)
            PermissionAction.BREAK -> model.scheduleBreak(settings.restMinutes)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val operation = intent
        intent = null
        warning = !granted
        if (granted && operation != null) whenAllowed(operation)
    }
    val withPermission: (PermissionAction) -> Unit = { operation ->
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            warning = false
            whenAllowed(operation)
        } else if (Build.VERSION.SDK_INT >= 33) {
            intent = operation
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            warning = true
        }
    }
    ScreenColumn(modifier) {
        PageTitle("Ajustes")
        status.feedback?.let { InfoLine(it, R.drawable.ic_check, Emerald) }
        status.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
        if (status.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (warning || status.error?.contains("Ajustes de Android") == true) {
            Panel {
                Text("Permite los avisos para recibir notificaciones en el dispositivo.")
                TextButton({
                    context.startActivity(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName))
                }) { Text("Abrir ajustes de Android") }
            }
        }

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(R.drawable.ic_notifications, Sky)
                RowTitle("Avisos operativos", "Pedidos, asistencia y alertas de stock", Modifier.weight(1f))
                Switch(
                    settings.alerts,
                    { if (it) withPermission(PermissionAction.ALERTS) else model.alerts(false) },
                    enabled = !session.isDemo && !status.running,
                )
            }
            if (session.isDemo) {
                Text("Disponible con una sesión real.", color = Mist, style = MaterialTheme.typography.bodySmall)
            } else {
                TextButton({ showFirebase = !showFirebase }) { Text(if (showFirebase) "Ocultar Firebase" else "Configurar Firebase") }
                AnimatedVisibility(showFirebase) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (model.firebaseAvailable) {
                            OutlinedTextField(
                                push, { push = it.take(200) }, Modifier.fillMaxWidth(),
                                label = { Text("Ruta de registro FCM") }, singleLine = true,
                                supportingText = { Text("Usa la ruta instalada en tu servidor.") },
                            )
                            if (push != settings.pushPath) {
                                TextButton({ model.pushPath(push) }, enabled = settings.alerts && !status.running) {
                                    Text(if (push.isBlank()) "Desvincular dispositivo" else "Vincular dispositivo")
                                }
                            } else if (settings.pushPath.isNotBlank()) {
                                Tag("Dispositivo vinculado")
                            }
                        } else {
                            InfoLine("Este APK no tiene un proyecto de Firebase configurado.", R.drawable.ic_cloud, Amber)
                        }
                    }
                }
            }
        }

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconTile(R.drawable.ic_attendance, Emerald)
                    RowTitle("Pausa de trabajo", "Programa un recordatorio de descanso")
                }
                FilterRow {
                    listOf(15, 25, 45).forEach { min ->
                        SelectFilter("$min min", min == settings.restMinutes) {
                            if (!scheduled) model.setBreakMinutes(min)
                        }
                    }
                }
                if (scheduled) {
                    Tag("Recordatorio activo")
                    OutlinedButton(model::cancelBreak, Modifier.fillMaxWidth(), enabled = !status.running) {
                        Text("Cancelar recordatorio")
                    }
                } else {
                    PrimaryButton(
                        "Programar pausa", { withPermission(PermissionAction.BREAK) },
                        Modifier.fillMaxWidth(), enabled = !status.running, icon = R.drawable.ic_attendance,
                    )
                }
            }
        }

        if (!session.isDemo) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconTile(R.drawable.ic_ai, Emerald)
                    RowTitle("Control360 IA", "Extensión Gemini del servidor")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    assistant, { assistant = it.take(200) }, Modifier.fillMaxWidth(),
                    label = { Text("Ruta del asistente") }, singleLine = true,
                )
                if (assistant != settings.assistantPath) {
                    TextButton({ model.assistantPath(assistant) }, enabled = !status.running) { Text("Guardar ruta") }
                }
                Text(
                    "Gemini procesa tu pregunta y un resumen de datos operativos. Evita incluir información personal.",
                    color = Mist, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
