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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.data.remote.DEFAULT_ASSISTANT_PATH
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
    onMap: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val recent by model.recent.collectAsStateWithLifecycle()
    var closeSession by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(modifier) {
        IllustratedSurface(R.drawable.art_security, minimumHeight = 174.dp) {
            Avatar(session.account.name, 55.dp)
            Text(session.account.name, style = MaterialTheme.typography.headlineSmall, color = Snow)
            Text(session.account.username, style = MaterialTheme.typography.bodyMedium, color = Mist)
            Tag(session.account.role.label, Emerald, dot = false)
        }
        if (session.isDemo) {
            InfoLine("Sesión de demostración", R.drawable.ic_person)
        } else if (session.isFirebase) {
            InfoLine("Cuenta conectada a Firebase", R.drawable.ic_cloud)
        } else {
            InfoLine(session.server.orEmpty(), R.drawable.ic_cloud)
        }
        Panel(onClick = onSettings) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(R.drawable.ic_settings, Sky)
                RowTitle("Ajustes", "Avisos, pausas y servicios", Modifier.weight(1f))
                Glyph(R.drawable.ic_next, tint = Mist)
            }
        }
        WarehouseMapLink(onMap)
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
            } else if (session.isFirebase) {
                Text("Android comprueba las novedades de Firestore en segundo plano.", color = Mist,
                    style = MaterialTheme.typography.bodySmall)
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

        if (!session.isDemo && !session.isFirebase) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconTile(R.drawable.ic_ai, Emerald)
                    RowTitle(stringResource(R.string.assistant_name), "Extensión Gemini del servidor")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    assistant, { assistant = it.take(200) }, Modifier.fillMaxWidth(),
                    label = { Text("Ruta del asistente (opcional)") }, singleLine = true,
                    placeholder = { Text(DEFAULT_ASSISTANT_PATH) },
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
