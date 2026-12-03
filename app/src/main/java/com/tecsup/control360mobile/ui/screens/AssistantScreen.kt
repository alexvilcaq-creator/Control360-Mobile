package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.AiScope
import com.tecsup.control360mobile.domain.AssistantLink
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.AssistantViewModel
import kotlinx.coroutines.flow.first

@Composable
internal fun AssistantScreen(
    viewModel: AssistantViewModel,
    path: String,
    demo: Boolean,
    configure: () -> Unit,
    modifier: Modifier = Modifier,
    firebase: Boolean = false,
    role: Role = Role.SELLER,
    openResult: (AssistantLink) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var question by rememberSaveable { mutableStateOf("") }
    val example = when (state.scope) {
        AiScope.INVENTORY -> "¿Qué productos tienen poco stock y necesitan reposición?"
        AiScope.ORDERS -> "¿Qué pedidos deberían prepararse primero?"
        AiScope.WAREHOUSE -> "Resume la situación del almacén."
    }
    val suggestions = if (firebase) when (role) {
        Role.ADMIN -> listOf("¿Qué productos necesitan reposición?", "¿Cómo van los pedidos y los cobros de hoy?", "¿Cuántas incidencias hubo esta semana?")
        Role.SELLER -> listOf("¿Qué productos están disponibles?", "¿Cómo van mis pedidos de hoy?", "¿Cuánto he cobrado esta semana?")
        Role.WAREHOUSE -> listOf("¿Qué pedidos tengo en preparación?", "¿Qué productos debo preparar?", "¿Qué estantes están registrados?")
    } else listOf(example)

    LaunchedEffect(path, demo) { if (!demo) viewModel.check(path) }
    LaunchedEffect(state.messages.size, state.waiting, state.error) {
        if (state.messages.isNotEmpty()) {
            val last = state.messages.lastIndex + if (state.waiting || state.error != null) 1 else 0
            snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > last }
            list.animateScrollToItem(last)
        }
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            AnimatedVisibility(!keyboardVisible && (!firebase || state.messages.isEmpty()), enter = fadeIn(), exit = fadeOut()) {
                IllustratedHeader(
                    stringResource(R.string.assistant_name), "Análisis de pedidos e inventario",
                    R.drawable.art_assistant, R.drawable.ic_ai, compact = state.messages.isNotEmpty(),
                )
            }
            if (demo) {
                StatePanel(
                    "Disponible con una cuenta conectada",
                    "Conecta tu servidor e inicia sesión para consultar sus pedidos e inventario. El administrador del servidor habilita Gemini.",
                    R.drawable.ic_ai,
                )
            } else if (state.availability?.ready == false) {
                val detail = state.availability?.message ?: "Gemini está pendiente de configuración en el servidor."
                if (firebase) {
                    StatePanel("Vendia IA", detail, R.drawable.ic_ai, Sky)
                } else {
                    StatePanel("Activa Vendia IA", detail, R.drawable.ic_ai, Sky, "Ajustes de la ruta", configure)
                    Text("En Django, publica api/v1/mobile/assistant/ y guarda CONTROL360_GEMINI_KEY como secreto del servidor.",
                        style = MaterialTheme.typography.bodySmall, color = Mist)
                }
                OutlinedButton({ viewModel.check(path) }) { Text("Comprobar de nuevo") }
            } else {
                if (state.checking) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Comprobando Vendia IA…", style = MaterialTheme.typography.bodySmall, color = Mist)
                }
                state.checkError?.let { message ->
                    InfoLine(message, R.drawable.ic_warning, Amber)
                    TextButton({ viewModel.check(path) }) { Text("Volver a comprobar") }
                }
                if (!firebase) {
                    FilterRow {
                        AiScope.entries.forEach { scope ->
                            SelectFilter(scope.label, scope == state.scope) { viewModel.scope(scope) }
                        }
                    }
                } else if (state.messages.isNotEmpty() && !keyboardVisible) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ viewModel.clear(); question = "" }, enabled = !state.waiting) { Text("Nueva conversación") }
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    state = list, verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.messages.isEmpty()) {
                        item {
                            Panel(color = PanelHigh) {
                                Text("¿Qué quieres revisar?", style = MaterialTheme.typography.titleLarge)
                                Text("Consulta los datos de tu cuenta con Gemini.", color = Mist)
                                suggestions.forEach { suggestion ->
                                    TextButton({ question = suggestion }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                                        Text(suggestion)
                                    }
                                }
                            }
                        }
                    }
                    items(state.messages) { message ->
                        Box(
                            Modifier.fillMaxWidth(),
                            contentAlignment = if (message.model == null) Alignment.CenterEnd else Alignment.CenterStart,
                        ) {
                            Panel(
                                Modifier.fillMaxWidth(if (message.model == null) 0.88f else 1f),
                                color = if (message.model == null) PanelHigh else Petrol,
                                padding = 14.dp,
                            ) {
                                if (message.model != null) {
                                    Text("Gemini · ${message.model}", style = MaterialTheme.typography.labelMedium, color = Emerald)
                                    Spacer(Modifier.height(6.dp))
                                }
                                Text(message.text, style = MaterialTheme.typography.bodyMedium)
                                message.sections.forEach { section ->
                                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = PanelHigh)
                                    Text(section.title, style = MaterialTheme.typography.titleSmall, color = Sky)
                                    section.lines.forEach { line ->
                                        Text(line, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
                                    }
                                    section.links.forEach { link ->
                                        TextButton({ openResult(link) }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(link.label) }
                                    }
                                }
                            }
                        }
                    }
                    if (state.waiting) {
                        item {
                            Panel(color = PanelHigh) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text("Analizando los datos…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    state.error?.let { error ->
                        item {
                            if (state.missing) StatePanel(
                                "Configuración pendiente", error, R.drawable.ic_warning, Amber, "Ver configuración", configure,
                            ) else InfoLine(error, R.drawable.ic_warning, Amber)
                            if (state.canRetry) TextButton({ viewModel.retry(path) }) { Text("Reintentar pregunta") }
                        }
                    }
                }
                OutlinedTextField(
                    question, { question = it.take(600) }, Modifier.fillMaxWidth(),
                    label = { Text("Pregunta sobre tus operaciones") }, maxLines = 3,
                    enabled = !state.waiting && state.availability?.ready == true,
                    trailingIcon = {
                        IconButton(
                            {
                                viewModel.send(question, path)
                                question = ""
                            }, enabled = question.isNotBlank() && !state.waiting && state.availability?.ready == true,
                        ) { Glyph(R.drawable.ic_send, "Enviar pregunta", tint = Emerald) }
                    },
                )
            }
        }
    }
}
