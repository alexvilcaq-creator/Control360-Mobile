package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.AiScope
import com.tecsup.control360mobile.domain.AssistantNotConfigured
import com.tecsup.control360mobile.domain.Control360Repository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ChatMessage(val text: String, val model: String? = null)

internal data class ChatUi(
    val scope: AiScope = AiScope.WAREHOUSE,
    val messages: List<ChatMessage> = emptyList(),
    val waiting: Boolean = false,
    val error: String? = null,
    val missing: Boolean = false,
)

internal class AssistantViewModel(private val repository: Control360Repository) : ViewModel() {
    private val _state = MutableStateFlow(ChatUi())
    val state = _state.asStateFlow()

    fun scope(scope: AiScope) = _state.update { it.copy(scope = scope) }

    fun send(question: String, path: String) {
        val text = question.trim()
        val current = _state.value
        if (text.isEmpty() || text.length > 600 || current.waiting || path.isBlank()) return
        _state.value = current.copy(
            waiting = true, messages = (current.messages + ChatMessage(text)).takeLast(38),
            error = null, missing = false,
        )
        viewModelScope.launch {
            val result = attempt { repository.ask(text, current.scope, path) }
            _state.update { state ->
                result.fold(
                    { answer -> state.copy(waiting = false, messages = state.messages + ChatMessage(answer.text, answer.model)) },
                    { error ->
                        state.copy(waiting = false, error = error.toUiMessage(), missing = error is AssistantNotConfigured)
                    },
                )
            }
        }
    }
}
