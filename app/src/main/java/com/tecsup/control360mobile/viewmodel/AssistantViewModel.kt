package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.AssistantContext
import com.tecsup.control360mobile.data.repository.FirebaseOperations
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.AiScope
import com.tecsup.control360mobile.domain.AssistantAvailability
import com.tecsup.control360mobile.domain.AssistantNotConfigured
import com.tecsup.control360mobile.domain.AssistantSection
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.OperationError
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ChatMessage(val text: String, val model: String? = null, val sections: List<AssistantSection> = emptyList())

internal data class ChatUi(
    val scope: AiScope = AiScope.INVENTORY,
    val messages: List<ChatMessage> = emptyList(),
    val waiting: Boolean = false,
    val error: String? = null,
    val missing: Boolean = false,
    val checking: Boolean = true,
    val availability: AssistantAvailability? = null,
    val canRetry: Boolean = false,
)

internal class AssistantViewModel(private val repository: Control360Repository) : ViewModel() {
    private val _state = MutableStateFlow(ChatUi())
    val state = _state.asStateFlow()

    private var checkJob: Job? = null
    private var context = AssistantContext()

    fun check(path: String) {
        if (checkJob?.isActive == true || _state.value.waiting) return
        _state.update {
            it.copy(checking = true, missing = false,
                error = it.error.takeUnless { _ -> it.missing })
        }
        checkJob = viewModelScope.launch {
            val result = attempt { repository.assistantAvailability(path) }
            val availability = result.getOrElse { AssistantAvailability(false, it.toUiMessage()) }
            _state.update {
                it.copy(checking = false, availability = availability)
            }
        }
    }

    fun scope(scope: AiScope) = _state.update { it.copy(scope = scope) }

    fun clear() {
        if (_state.value.waiting) return
        context = AssistantContext()
        _state.update { it.copy(messages = emptyList(), error = null, canRetry = false, missing = false) }
    }

    fun retry(path: String) {
        val current = _state.value
        if (!current.canRetry) return
        current.messages.lastOrNull()?.takeIf { it.model == null }?.let { send(it.text, path, retry = true) }
    }

    fun send(question: String, path: String, retry: Boolean = false) {
        val text = question.trim()
        val current = _state.value
        if (text.isEmpty() || text.length > 600 || current.waiting || current.checking || current.availability?.ready != true) return
        _state.value = current.copy(
            waiting = true, messages = if (retry) current.messages else (current.messages + ChatMessage(text)).takeLast(38),
            error = null, missing = false, canRetry = false,
        )
        viewModelScope.launch {
            val result = attempt {
                if (repository is FirebaseOperations) {
                    repository.askConversation(text, context).also { context = it.context }.answer
                } else repository.ask(text, current.scope, path)
            }
            _state.update { state ->
                result.fold(
                    { answer -> state.copy(waiting = false, messages = state.messages + ChatMessage(answer.text, answer.model, answer.sections)) },
                    { error ->
                        state.copy(waiting = false, error = error.toUiMessage(), missing = error is AssistantNotConfigured,
                            canRetry = (error as? OperationError)?.status in setOf(408, 429, 503))
                    },
                )
            }
        }
    }
}
