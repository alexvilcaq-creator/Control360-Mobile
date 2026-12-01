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
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.AssistantViewModel

@Composable
internal fun AssistantScreen(
    viewModel: AssistantViewModel,
    path: String,
    demo: Boolean,
    configure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var question by rememberSaveable { mutableStateOf("") }
    val configured = !demo && path.isNotBlank()
    val example = when (state.scope) {
        AiScope.INVENTORY -> "¿Qué productos necesitan reposición?"
        AiScope.ORDERS -> "¿Qué pedidos deberían prepararse primero?"
        AiScope.WAREHOUSE -> "Resume la situación del almacén."
    }

    LaunchedEffect(state.messages.size, state.waiting, state.error) {
        val last = list.layoutInfo.totalItemsCount - 1
        if (state.messages.isNotEmpty() && last >= 0) list.animateScrollToItem(last)
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            AnimatedVisibility(!keyboardVisible, enter = fadeIn(), exit = fadeOut()) {
                IllustratedHeader(
                    stringResource(R.string.assistant_name), "Análisis de pedidos e inventario",
                    R.drawable.art_assistant, R.drawable.ic_ai, compact = state.messages.isNotEmpty(),
                )
            }
            if (!configured) {
                StatePanel(
                    "Configuración pendiente",
                    if (demo) "El asistente necesita una sesión real y el servicio Gemini habilitado en el servidor."
                    else "Habilita la extensión de Gemini en el servidor y registra su ruta en el perfil.",
                    R.drawable.ic_ai, Sky, "Ver configuración".takeUnless { demo },
                    configure.takeUnless { demo },
                )
            } else {
                FilterRow {
                    AiScope.entries.forEach { scope ->
                        SelectFilter(scope.label, scope == state.scope) { viewModel.scope(scope) }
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
                                TextButton({ question = example }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                                    Text(example)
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
                        }
                    }
                }
                OutlinedTextField(
                    question, { question = it.take(600) }, Modifier.fillMaxWidth(),
                    label = { Text("Pregunta sobre tus operaciones") }, maxLines = 3,
                    enabled = !state.waiting,
                    trailingIcon = {
                        IconButton(
                            {
                                viewModel.send(question, path)
                                question = ""
                            }, enabled = question.isNotBlank() && !state.waiting,
                        ) { Glyph(R.drawable.ic_send, "Enviar pregunta", tint = Emerald) }
                    },
                )
            }
        }
    }
}
