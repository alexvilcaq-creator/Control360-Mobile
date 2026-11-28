package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.Notice
import com.tecsup.control360mobile.domain.Read
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class NoticesViewModel(private val repository: Control360Repository) :
    PagedViewModel<Unit, Notice>(Unit, { _, page -> Read(repository.notices(page)) }) {

    private val _action = MutableStateFlow(ActionStatus())
    val action = _action.asStateFlow()

    fun markRead(id: Long?) {
        if (_action.value.running) return
        _action.value = ActionStatus(running = true)
        viewModelScope.launch {
            val result = attempt { repository.markRead(id) }
            _action.value = ActionStatus(error = result.exceptionOrNull()?.toUiMessage())
            if (result.isSuccess) refresh()
        }
    }
}
