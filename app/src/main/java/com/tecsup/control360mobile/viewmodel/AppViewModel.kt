package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.AppGraph
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Role
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class FormStatus(val busy: Boolean = false, val error: String? = null)

internal class AppViewModel(private val graph: AppGraph) : ViewModel() {
    val access = graph.sessions.access
    val firebaseAvailable get() = graph.firebaseAccounts != null
    val settings = graph.preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val _form = MutableStateFlow(FormStatus())
    val form = _form.asStateFlow()

    init {
        restore(retry = false)
    }

    fun restore(retry: Boolean = true) {
        submit { graph.sessions.restore(retry) }
    }

    fun login(user: String, password: String) = submit { graph.sessions.login(user, password) }
    fun loginFirebase(email: String, password: String) = submit { graph.sessions.loginFirebase(email, password) }

    fun demo(role: Role) = submit { graph.sessions.demo(role) }

    fun configure(server: String, ai: String, onSaved: () -> Unit) = submit(onSaved) {
        graph.sessions.configure(server, ai)
    }

    fun logout() = submit {
        val active = graph.sessions.current
        val path = graph.preferences.settings.first().pushPath
        if (active != null && !active.isFirebase && path.isNotEmpty()) {
            withTimeoutOrNull(3_000L) { attempt { graph.push.unregister(active, path) } }
        }
        graph.sessions.signOut()
    }

    fun clearError() {
        if (!_form.value.busy) _form.value = FormStatus()
    }

    private fun submit(onSaved: () -> Unit = {}, block: suspend () -> Unit) {
        if (_form.value.busy) return
        _form.value = FormStatus(busy = true)
        viewModelScope.launch {
            val result = attempt(block)
            _form.value = FormStatus(error = result.exceptionOrNull()?.toUiMessage())
            if (result.isSuccess) onSaved()
        }
    }
}
