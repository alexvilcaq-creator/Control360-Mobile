package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.Dashboard
import com.tecsup.control360mobile.domain.Read
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class DashboardViewModel(
    private val repository: Control360Repository,
    private val publish: suspend (Read<Dashboard>) -> Unit,
) : ViewModel() {
    private val _content = MutableStateFlow<Content<Dashboard>>(Content.Loading)
    val content = _content.asStateFlow()
    private var job: Job? = null

    fun refresh() {
        if (job?.isActive == true) return
        _content.value = Content.Loading
        job = viewModelScope.launch {
            val result = attempt { repository.dashboard() }
            _content.value = result.toContent()
            result.getOrNull()?.let { attempt { publish(it) } }
        }
    }
}
