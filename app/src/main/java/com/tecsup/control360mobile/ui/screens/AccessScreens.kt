package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.FormStatus

@Composable
internal fun LoginScreen(
    settings: Settings,
    form: FormStatus,
    onLogin: (String, String) -> Unit,
    onConfigure: () -> Unit,
    recovery: FormStatus,
    onResetPassword: (String) -> Unit,
    onClearRecovery: () -> Unit,
    notice: String?,
    retrySession: (() -> Unit)?,
    modifier: Modifier = Modifier,
    firebase: Boolean = false,
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    var validation by rememberSaveable { mutableStateOf(false) }
    var recoveryEmail by rememberSaveable { mutableStateOf<String?>(null) }
    val submit = {
        validation = true
        if (username.isNotBlank() && password.isNotEmpty() && (firebase || settings.server.isNotBlank())) {
            onLogin(username, password)
            revealed = false
        }
    }

    ScreenColumn(modifier) {
        VendiaLogo()
        PageTitle("Iniciar sesión", if (firebase) "Usa el correo de tu cuenta de Vendia." else "Usa tu cuenta de Control360.")
        if (notice != null && form.error == null) InfoLine(notice, tint = Amber)
        if (retrySession != null) {
            OutlinedButton(retrySession, enabled = !form.busy, modifier = Modifier.fillMaxWidth()) { Text("Recuperar sesión") }
        }
        if (!firebase && settings.server.isBlank()) {
            Panel(padding = 12.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(R.drawable.ic_cloud, Sky, 36.dp)
                    RowTitle("Conecta tu servidor", "Accede a tus cuentas, pedidos e inventario reales.", Modifier.weight(1f))
                }
                TextButton(onConfigure) { Text("Configurar servidor") }
            }
        } else if (!firebase) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(settings.server, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Mist)
                TextButton(onConfigure) { Text("Cambiar") }
            }
        }
        Panel(padding = 18.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    username, { username = it.take(254); validation = false },
                    label = { Text(if (firebase) "Correo electrónico" else "Usuario o correo") }, singleLine = true,
                    leadingIcon = { Glyph(R.drawable.ic_person) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (firebase) KeyboardType.Email else KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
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
                    stringResource(R.string.sign_in_action, stringResource(R.string.app_name)), submit, Modifier.fillMaxWidth(),
                    enabled = firebase || settings.server.isNotBlank(), busy = form.busy, icon = R.drawable.ic_next,
                )
            }
        }
        if (firebase) {
            TextButton(
                onClick = {
                    onClearRecovery()
                    recoveryEmail = username
                },
                enabled = !form.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("¿Olvidaste tu contraseña?")
            }
        }
    }
    val email = recoveryEmail
    if (email != null) {
        val close: () -> Unit = {
            if (!recovery.busy) {
                recoveryEmail = null
                onClearRecovery()
            }
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Restablecer contraseña") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (recovery.feedback != null) {
                        Text(recovery.feedback)
                    } else {
                        OutlinedTextField(email, { recoveryEmail = it.take(254) }, label = { Text("Correo electrónico") },
                            singleLine = true, enabled = !recovery.busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        recovery.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
                        if (recovery.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                if (recovery.feedback != null) TextButton(close) { Text("Cerrar") }
                else TextButton({ onResetPassword(email) }, enabled = email.isNotBlank() && !recovery.busy) { Text("Enviar enlace") }
            },
            dismissButton = {
                if (recovery.feedback == null) TextButton(close, enabled = !recovery.busy) { Text("Cancelar") }
            },
        )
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
    ScreenColumn(modifier) {
        VendiaLogo()
        PageTitle("Conectar servidor", "Introduce la dirección que te dio el administrador de tu tienda.")
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    url, { url = it.take(512) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Dirección del servidor") },
                    placeholder = { Text("https://servidor.tuempresa.com/") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                )
                Text("Escribe la dirección base HTTPS, sin /api/v1/.", color = Mist,
                    style = MaterialTheme.typography.bodySmall)
                if (form.error != null) InfoLine(form.error, R.drawable.ic_warning, Coral)
                PrimaryButton("Verificar y conectar", { onSave(url, settings.assistantPath) },
                    Modifier.fillMaxWidth(), url.isNotBlank(), form.busy, R.drawable.ic_cloud)
            }
        }
        InfoLine("El celular debe poder acceder al servidor y confiar en su certificado HTTPS.", R.drawable.ic_lock)
    }
}
