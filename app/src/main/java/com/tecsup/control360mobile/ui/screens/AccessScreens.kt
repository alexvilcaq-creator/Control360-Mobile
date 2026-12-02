package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.FormStatus
import kotlinx.coroutines.launch

@Composable
internal fun WelcomeScreen(
    settings: Settings,
    onLogin: () -> Unit,
    onConfigure: () -> Unit,
    onDemo: (Role) -> Unit,
    form: FormStatus,
    alert: String?,
    retrySession: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var demoOptions by rememberSaveable { mutableStateOf(false) }
    val connected = settings.server.isNotBlank()
    Box(
        modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Petrol, Navy, Navy))),
        contentAlignment = Alignment.TopCenter,
    ) {
        ScreenColumn(Modifier.widthIn(max = 540.dp)) {
            VendiaLogo()
            PageTitle("Ventas y almacén", "Gestiona pedidos, existencias y ubicaciones con tu cuenta de Control360.")
            WelcomeTopics()
            if (alert != null) InfoLine(alert, tint = Amber)
            if (retrySession != null) {
                OutlinedButton(retrySession, modifier = Modifier.fillMaxWidth()) { Text("Recuperar sesión") }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (connected) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(R.drawable.ic_cloud, tint = Emerald)
                        Text(
                            settings.server, Modifier.weight(1f), color = Mist,
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onConfigure, enabled = !form.busy) { Text("Cambiar servidor") }
                    }
                }
                PrimaryButton(
                    if (connected) "Iniciar sesión" else "Conectar servidor",
                    if (connected) onLogin else onConfigure,
                    Modifier.fillMaxWidth(), enabled = !form.busy,
                    icon = if (connected) R.drawable.ic_next else R.drawable.ic_cloud,
                )
                OutlinedButton(
                    { onDemo(Role.SELLER) }, enabled = !form.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Probar como vendedor") }
                TextButton(
                    { demoOptions = !demoOptions }, enabled = !form.busy, modifier = Modifier.fillMaxWidth(),
                ) { Text(if (demoOptions) "Ocultar demostración" else "Explorar demostración") }
            }
            AnimatedVisibility(demoOptions) { DemoRolePicker(form.busy, onDemo) }
        }
    }
}

private enum class WelcomeTopic(
    val label: String, val title: String, val description: String, val artwork: Int, val icon: Int,
) {
    ORDERS(
        "Pedidos", "Sigue cada pedido", "Consulta su estado desde el registro hasta la entrega.",
        R.drawable.art_dispatch, R.drawable.ic_orders,
    ),
    INVENTORY(
        "Inventario", "Consulta existencias", "Encuentra productos por nombre, SKU o código.",
        R.drawable.art_storefront, R.drawable.ic_inventory,
    ),
    WAREHOUSE(
        "Mapa", "Ubica tus productos", "Busca por zona, pasillo y estante en el plano del almacén.",
        R.drawable.warehouse_hero, R.drawable.ic_map,
    ),
}

@Composable
private fun WelcomeTopics() {
    val topics = WelcomeTopic.entries
    val pager = rememberPagerState { topics.size }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(pager, Modifier.fillMaxWidth()) { index ->
            val topic = topics[index]
            IllustratedSurface(topic.artwork, minimumHeight = 176.dp) {
                IconTile(topic.icon, Sky, 34.dp)
                Text(topic.title, style = MaterialTheme.typography.headlineSmall, color = Snow)
                Text(topic.description, style = MaterialTheme.typography.bodyMedium, color = Snow)
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            topics.forEachIndexed { index, topic ->
                SegmentedButton(
                    selected = pager.currentPage == index,
                    onClick = { scope.launch { pager.animateScrollToPage(index) } },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = topics.size),
                ) { Text(topic.label) }
            }
        }
    }
}

@Composable
private fun DemoRolePicker(busy: Boolean, onDemo: (Role) -> Unit) {
    Panel {
        Text("Elige un perfil de demostración", style = MaterialTheme.typography.titleMedium)
        Text("Practica con datos de ejemplo en este dispositivo.", color = Mist)
        Column {
            Role.entries.forEach { role ->
                TextButton({ onDemo(role) }, enabled = !busy) {
                    Text(if (role == Role.SELLER) "Vendedor" else role.label)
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
        VendiaLogo()
        PageTitle("Iniciar sesión", "Usa tu cuenta de Control360.")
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
                    stringResource(R.string.sign_in_action, stringResource(R.string.app_name)), submit, Modifier.fillMaxWidth(),
                    enabled = settings.server.isNotBlank(), busy = form.busy, icon = R.drawable.ic_next,
                )
            }
        }
        OutlinedButton(
            { demoOptions = !demoOptions }, enabled = !form.busy, modifier = Modifier.fillMaxWidth(),
        ) { Text("Probar con datos de ejemplo") }
        AnimatedVisibility(demoOptions) { DemoRolePicker(form.busy, onDemo) }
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
