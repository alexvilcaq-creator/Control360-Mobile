package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.AppGraph
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Read
import com.tecsup.control360mobile.domain.Recent
import com.tecsup.control360mobile.domain.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class ProfileViewModel(private val graph: AppGraph, private val session: Session) : ViewModel() {
    private val _recent = MutableStateFlow<Content<List<Recent>>>(Content.Loading)
    val recent = _recent.asStateFlow()
    val breakScheduled = graph.work.breakScheduled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)
    val firebaseAvailable get() = graph.push.available

    private val _status = MutableStateFlow(ActionStatus())
    val status = _status.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _recent.value = attempt { Read(graph.repository(session).recent()) }.toContent()
        }
    }

    fun alerts(enabled: Boolean) = submit(if (enabled) "Avisos activados." else "Avisos desactivados.") {
        if (session.isDemo) throw OperationError("Los avisos del servidor requieren una sesión real.")
        if (enabled && !graph.deviceNotifications.eventsAllowed()) {
            throw OperationError("Permite las notificaciones de operaciones en Ajustes de Android.")
        }
        graph.sessions.privateData(session) { graph.preferences.alerts(enabled) }
        if (enabled) {
            graph.work.startSync()
            graph.work.syncNow()
        } else {
            val path = graph.preferences.settings.first().pushPath
            if (!session.isFirebase) withTimeoutOrNull(3_000L) { attempt { graph.push.unregister(session, path) } }
            graph.deviceNotifications.clear()
        }
    }

    fun setBreakMinutes(minutes: Int) = submit {
        graph.sessions.privateData(session) { graph.preferences.restMinutes(minutes) }
    }

    fun scheduleBreak(minutes: Int) = submit("Pausa programada.") {
        if (!graph.deviceNotifications.restAllowed()) throw OperationError("Permite los avisos de pausas en Ajustes de Android.")
        graph.sessions.privateData(session) { graph.work.scheduleBreak(minutes) }
    }

    fun cancelBreak() = submit("Pausa cancelada.") { graph.work.cancelBreak() }

    fun assistantPath(path: String) = submit("Ruta de IA guardada.") {
        graph.sessions.privateData(session) { graph.sessions.configureAssistant(path) }
    }

    fun pushPath(path: String) = submit(if (path.isBlank()) "Vinculación eliminada." else "Dispositivo vinculado.") {
        val cleaned = graph.push.path(path)
        val settings = graph.preferences.settings.first()
        if (cleaned.isEmpty()) {
            withTimeoutOrNull(3_000L) { attempt { graph.push.unregister(session, settings.pushPath) } }
        } else {
            if (!settings.alerts || session.isDemo || !firebaseAvailable) {
                throw OperationError("Activa los avisos y configura Firebase para vincular este dispositivo.")
            }
            val connected = withTimeoutOrNull(36_000L) { graph.push.register(session, cleaned); true }
            if (connected != true) throw OperationError("La vinculación superó el tiempo de espera.")
        }
        graph.sessions.privateData(session) { graph.preferences.push(cleaned) }
    }

    private fun submit(feedback: String? = null, action: suspend () -> Unit) {
        if (_status.value.running) return
        _status.value = ActionStatus(running = true)
        viewModelScope.launch {
            val result = attempt(action)
            _status.value = result.fold(
                { ActionStatus(feedback = feedback) },
                { ActionStatus(error = it.toUiMessage()) },
            )
        }
    }
}
