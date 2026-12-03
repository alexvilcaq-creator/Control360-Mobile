package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.AppGraph
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.OperationError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class FormStatus(val busy: Boolean = false, val error: String? = null, val feedback: String? = null)

internal class AppViewModel(private val graph: AppGraph) : ViewModel() {
    val access = graph.sessions.access
    val firebaseAvailable get() = graph.firebaseAccounts != null
    val settings = graph.preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val _form = MutableStateFlow(FormStatus())
    val form = _form.asStateFlow()
    private val _recovery = MutableStateFlow(FormStatus())
    val recovery = _recovery.asStateFlow()

    init {
        restore(retry = false)
    }

    fun restore(retry: Boolean = true) {
        submit { graph.sessions.restore(retry) }
    }

    fun login(user: String, password: String) = submit { graph.sessions.login(user, password) }
    fun loginFirebase(email: String, password: String) = submit { graph.sessions.loginFirebase(email, password) }

    fun resetPassword(email: String) = submit(
        status = _recovery, feedback = "Si existe una cuenta para ese correo, recibirás un enlace para restablecer tu contraseña.",
    ) {
        val accounts = graph.firebaseAccounts ?: throw OperationError("Firebase Authentication no está configurado.")
        accounts.sendPasswordReset(email)
    }

    fun clearRecovery() {
        if (!_recovery.value.busy) _recovery.value = FormStatus()
    }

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

    private fun submit(
        onSaved: () -> Unit = {}, status: MutableStateFlow<FormStatus> = _form,
        feedback: String? = null, block: suspend () -> Unit,
    ) {
        if (_form.value.busy || _recovery.value.busy) return
        status.value = FormStatus(busy = true)
        viewModelScope.launch {
            val result = attempt(block)
            status.value = result.fold({ FormStatus(feedback = feedback) }, { FormStatus(error = it.toUiMessage()) })
            if (result.isSuccess) onSaved()
        }
    }
}
