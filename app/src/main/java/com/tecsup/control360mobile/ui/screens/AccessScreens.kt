package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.FormStatus

@Composable
internal fun WelcomeScreen(
    onLogin: () -> Unit,
    onDemo: () -> Unit,
    form: FormStatus,
    alert: String?,
    retrySession: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    ScreenColumn(modifier) {
        Control360Logo(Modifier.width(206.dp).height(55.dp))
        Spacer(Modifier.height(6.dp))
        AnimatedVisibility(visible, enter = fadeIn() + slideInVertically { it / 5 }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 340.dp).aspectRatio(1.5f)
                        .clip(MaterialTheme.shapes.extraLarge),
                ) {
                    AsyncImage(
                        model = R.drawable.art_storefront, contentDescription = null, modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                    )
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color.Transparent, Navy.copy(alpha = 0.26f)),
                    )))
                }
                Text("Control360 Móvil", style = MaterialTheme.typography.displaySmall)
                Text(
                    "Consulta pedidos, localiza productos y gestiona tu turno desde el almacén.",
                    style = MaterialTheme.typography.bodyLarge, color = Mist,
                )
                if (alert != null) InfoLine(alert, tint = Amber)
                if (retrySession != null) {
                    OutlinedButton(retrySession, modifier = Modifier.fillMaxWidth()) { Text("Recuperar sesión") }
                }
                PrimaryButton(
                    "Iniciar sesión", onLogin, Modifier.fillMaxWidth(),
                    enabled = !form.busy, icon = R.drawable.ic_next,
                )
                OutlinedButton(onDemo, enabled = !form.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Explorar demostración")
                }
            }
        }
    }
}

@Composable
internal fun LoginScreen(
    settings: Settings,
    form: FormStatus,
    onLogin: (String, String) -> Unit,
    onConfigure: () -> Unit,
    onDemo: (Role) -> Unit,
    notice: String?,
    retrySession: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    var validation by rememberSaveable { mutableStateOf(false) }
    var demoOptions by remember { mutableStateOf(false) }
    val submit = {
        validation = true
        if (username.isNotBlank() && password.isNotEmpty() && settings.server.isNotBlank()) {
            onLogin(username, password)
            revealed = false
        }
    }

    ScreenColumn(modifier) {
        Control360Logo(Modifier.width(206.dp).height(55.dp))
        IllustratedHeader(
            "Iniciar sesión", "Usa tu cuenta de Control360 web.",
            R.drawable.art_security, R.drawable.ic_lock, compact = true,
        )
        if (notice != null && form.error == null) InfoLine(notice, tint = Amber)
        if (retrySession != null) {
            OutlinedButton(retrySession, enabled = !form.busy, modifier = Modifier.fillMaxWidth()) { Text("Recuperar sesión") }
        }
        if (settings.server.isBlank()) {
            Panel(padding = 12.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(R.drawable.ic_cloud, Sky, 36.dp)
                    RowTitle("Conecta tu servidor", "Accede a tus cuentas, pedidos e inventario reales.", Modifier.weight(1f))
                }
                TextButton(onConfigure) { Text("Configurar servidor") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(settings.server, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Mist)
                TextButton(onConfigure) { Text("Cambiar") }
            }
        }
        Panel(padding = 18.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    username, { username = it.take(254); validation = false },
                    label = { Text("Usuario o correo") }, singleLine = true,
                    leadingIcon = { Glyph(R.drawable.ic_person) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                    isError = validation && username.isBlank(), enabled = !form.busy,
                )
                OutlinedTextField(
                    password, { password = it.take(4096); validation = false },
                    label = { Text("Contraseña") }, singleLine = true,
                    leadingIcon = { Glyph(R.drawable.ic_lock) },
                    trailingIcon = {
                        IconButton(onClick = { revealed = !revealed }) {
                            Glyph(
                                if (revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                                if (revealed) "Ocultar contraseña" else "Mostrar contraseña",
                            )
                        }
                    },
                    visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                    isError = validation && password.isEmpty(), enabled = !form.busy,
                )
                if (validation && (username.isBlank() || password.isEmpty())) {
                    Text("Completa el usuario y la contraseña.", color = Coral, style = MaterialTheme.typography.bodySmall)
                }
                if (form.error != null) InfoLine(form.error, R.drawable.ic_warning, Coral)
                PrimaryButton(
                    "Entrar a Control360", submit, Modifier.fillMaxWidth(),
                    enabled = settings.server.isNotBlank(), busy = form.busy, icon = R.drawable.ic_next,
                )
            }
        }
        OutlinedButton(
            { demoOptions = !demoOptions }, enabled = !form.busy, modifier = Modifier.fillMaxWidth(),
        ) { Text("Probar con datos de ejemplo") }
        AnimatedVisibility(demoOptions) {
            Panel {
                Text("Explora la demostración sin cuenta", style = MaterialTheme.typography.titleSmall)
                Role.entries.forEach { role -> TextButton({ onDemo(role) }, enabled = !form.busy) { Text(role.label) } }
            }
        }
    }
}

@Composable
internal fun ServerScreen(
    settings: Settings,
    form: FormStatus,
    onSave: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var url by rememberSaveable(settings.server) { mutableStateOf(settings.server) }
    var ai by rememberSaveable(settings.assistantPath) { mutableStateOf(settings.assistantPath) }
    ScreenColumn(modifier) {
        PageTitle("Conexión", "Usa la dirección HTTPS desde la que tu equipo accede a Control360.")
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    url, { url = it.take(512) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Dirección del servidor") },
                    placeholder = { Text("https://control360.tuempresa.com/") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    ai, { ai = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Ruta del asistente (opcional)") },
                    supportingText = { Text("Ruta relativa del servicio de IA instalado en el mismo servidor.") },
                )
                if (form.error != null) InfoLine(form.error, R.drawable.ic_warning, Coral)
                PrimaryButton("Guardar conexión", { onSave(url, ai) }, Modifier.fillMaxWidth(), url.isNotBlank(), form.busy)
            }
        }
        InfoLine("El celular debe poder acceder al servidor y confiar en su certificado HTTPS.", R.drawable.ic_lock)
    }
}
