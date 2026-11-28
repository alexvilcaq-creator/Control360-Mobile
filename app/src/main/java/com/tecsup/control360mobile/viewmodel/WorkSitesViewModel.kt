package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.AppGraph
import com.tecsup.control360mobile.data.local.WorkSiteGeocoder
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.AddressMatch
import com.tecsup.control360mobile.domain.Session
import com.tecsup.control360mobile.domain.WorkSite
import com.tecsup.control360mobile.domain.WorkSiteDraft
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

internal data class WorkSiteAction(
    val busy: Boolean = false,
    val error: String? = null,
    val savedId: String? = null,
    val removedId: String? = null,
)

internal class WorkSitesViewModel(
    private val graph: AppGraph,
    private val session: Session,
    private val geocoder: WorkSiteGeocoder,
) : ViewModel() {
    private val _sites = MutableStateFlow<Content<List<WorkSite>>>(Content.Loading)
    val sites = _sites.asStateFlow()

    private val _action = MutableStateFlow(WorkSiteAction())
    val action = _action.asStateFlow()

    private val _lookup = MutableStateFlow<Content<List<AddressMatch>>?>(null)
    val lookup = _lookup.asStateFlow()
    private var lookupJob: Job? = null
    private var sitesJob: Job? = null

    init { refresh() }

    fun refresh() {
        sitesJob?.cancel()
        _sites.value = Content.Loading
        sitesJob = viewModelScope.launch {
            graph.preferences.workSites(session.scope)
                .catch { _sites.value = Content.Failed("Las ubicaciones guardadas no se pudieron leer.") }
                .collect { _sites.value = Content.Ready(it) }
        }
    }

    fun save(id: String?, draft: WorkSiteDraft) {
        write {
            val site = draft.toSite(id ?: UUID.randomUUID().toString())
            graph.preferences.saveWorkSite(session.scope, site)
            WorkSiteAction(savedId = site.id)
        }
    }

    fun remove(id: String) {
        write {
            graph.preferences.removeWorkSite(session.scope, id)
            WorkSiteAction(removedId = id)
        }
    }

    fun dismissAction() {
        if (!_action.value.busy) _action.value = WorkSiteAction()
    }

    fun findAddress(address: String) {
        lookupJob?.cancel()
        _lookup.value = Content.Loading
        lookupJob = viewModelScope.launch {
            _lookup.value = attempt { geocoder.find(address) }.fold(
                onSuccess = { Content.Ready(it) },
                onFailure = { Content.Failed(it.toUiMessage()) },
            )
        }
    }

    fun clearLookup() {
        lookupJob?.cancel()
        _lookup.value = null
    }

    private fun write(block: suspend () -> WorkSiteAction) {
        if (_action.value.busy) return
        _action.value = WorkSiteAction(busy = true)
        viewModelScope.launch {
            _action.value = attempt { graph.sessions.privateData(session, block) }.fold(
                onSuccess = { it },
                onFailure = { WorkSiteAction(error = it.toUiMessage()) },
            )
        }
    }
}
