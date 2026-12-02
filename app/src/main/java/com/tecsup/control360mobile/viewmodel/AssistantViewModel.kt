package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.AiScope
import com.tecsup.control360mobile.domain.AssistantAvailability
import com.tecsup.control360mobile.domain.AssistantNotConfigured
import com.tecsup.control360mobile.domain.Control360Repository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ChatMessage(val text: String, val model: String? = null)

internal data class ChatUi(
    val scope: AiScope = AiScope.INVENTORY,
    val messages: List<ChatMessage> = emptyList(),
    val waiting: Boolean = false,
    val error: String? = null,
    val missing: Boolean = false,
    val checking: Boolean = true,
    val availability: AssistantAvailability? = null,
    val checkError: String? = null,
)

internal class AssistantViewModel(private val repository: Control360Repository) : ViewModel() {
    private val _state = MutableStateFlow(ChatUi())
    val state = _state.asStateFlow()

    private var checkJob: Job? = null

    fun check(path: String) {
        checkJob?.cancel()
        _state.update {
            it.copy(checking = true, checkError = null, availability = null, missing = false,
                error = it.error.takeUnless { _ -> it.missing })
        }
        checkJob = viewModelScope.launch {
            val result = attempt { repository.assistantAvailability(path) }
            _state.update {
                it.copy(checking = false, availability = result.getOrNull(), checkError = result.exceptionOrNull()?.toUiMessage())
            }
        }
    }

    fun scope(scope: AiScope) = _state.update { it.copy(scope = scope) }

    fun send(question: String, path: String) {
        val text = question.trim()
        val current = _state.value
        if (text.isEmpty() || text.length > 600 || current.waiting || current.checking || current.availability?.ready == false) return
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
