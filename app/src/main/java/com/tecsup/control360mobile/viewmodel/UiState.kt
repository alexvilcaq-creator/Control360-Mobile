package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Page
import com.tecsup.control360mobile.domain.Read
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface Content<out T> {
    data object Loading : Content<Nothing>
    data class Ready<T>(val data: T, val cachedAt: Long? = null) : Content<T>
    data class Failed(val message: String) : Content<Nothing>
}

internal fun Throwable.toUiMessage(): String =
    (this as? OperationError)?.message ?: "Ocurrió un problema. Vuelve a intentar."

internal fun <T> Result<Read<T>>.toContent(): Content<T> = fold(
    { Content.Ready(it.value, it.cachedAt) },
    { Content.Failed(it.toUiMessage()) },
)

internal data class PagedUi<F, T>(
    val filters: F,
    val content: Content<List<T>> = Content.Loading,
    val total: Int = 0,
    val nextPage: Int? = null,
    val loadingMore: Boolean = false,
    val moreError: String? = null,
)

internal open class PagedViewModel<F, T>(
    initial: F,
    private val fetch: suspend (F, Int) -> Read<Page<T>>,
) : ViewModel() {
    private val _state = MutableStateFlow(PagedUi<F, T>(initial))
    val state = _state.asStateFlow()
    private var request: Job? = null

    init { loadFirst() }

    fun refresh() = loadFirst()

    fun resume() {
        if (request?.isActive != true) loadFirst()
    }

    fun filters(value: F, debounce: Boolean = false) {
        if (value == _state.value.filters) return
        _state.value = PagedUi(value)
        loadFirst(if (debounce) 300 else 0)
    }

    fun more() {
        val previous = _state.value
        val page = previous.nextPage ?: return
        val content = previous.content as? Content.Ready ?: return
        if (previous.loadingMore) return
        _state.value = previous.copy(loadingMore = true, moreError = null)
        request = viewModelScope.launch {
            attempt { fetch(previous.filters, page) }.fold(
                { result ->
                    _state.value = previous.copy(
                        content = Content.Ready(
                            content.data + result.value.items,
                            listOfNotNull(content.cachedAt, result.cachedAt).minOrNull(),
                        ),
                        total = result.value.count,
                        nextPage = (page + 1).takeIf { result.value.hasNext },
                        moreError = null,
                    )
                },
                { error -> _state.value = previous.copy(moreError = error.toUiMessage()) },
            )
        }
    }

    private fun loadFirst(wait: Long = 0) {
        request?.cancel()
        val filters = _state.value.filters
        _state.update { it.copy(content = Content.Loading, nextPage = null, loadingMore = false, moreError = null) }
        request = viewModelScope.launch {
            if (wait > 0) delay(wait)
            attempt { fetch(filters, 1) }.fold(
                { result ->
                    _state.value = PagedUi(
                        filters, Content.Ready(result.value.items, result.cachedAt), result.value.count,
                        2.takeIf { result.value.hasNext },
                    )
                },
                { _state.value = PagedUi(filters, Content.Failed(it.toUiMessage())) },
            )
        }
    }
}

internal data class DetailUi<T>(
    val content: Content<T> = Content.Loading,
    val busy: Boolean = false,
    val error: String? = null,
    val feedback: String? = null,
)

internal open class DetailViewModel<T>(private val fetch: suspend () -> Read<T>) : ViewModel() {
    private val _detail = MutableStateFlow(DetailUi<T>())
    val detail = _detail.asStateFlow()
    private var load: Job? = null

    init { refresh() }

    fun refresh() {
        if (_detail.value.busy || load?.isActive == true) return
        _detail.update { it.copy(content = Content.Loading, error = null) }
        load = viewModelScope.launch {
            val content = attempt(fetch).toContent()
            _detail.update { it.copy(content = content) }
        }
    }

    protected fun change(confirmation: String, apply: suspend (T) -> T) {
        val old = _detail.value
        val content = old.content as? Content.Ready ?: return
        if (old.busy || content.cachedAt != null) return
        _detail.value = old.copy(busy = true, error = null, feedback = null)
        viewModelScope.launch {
            attempt { apply(content.data) }.fold(
                { changed -> _detail.value = DetailUi(Content.Ready(changed), feedback = confirmation) },
                { error ->
                    _detail.value = old.copy(
                        error = if (error is com.tecsup.control360mobile.data.remote.NetworkError) {
                            "Se perdió la conexión. Actualiza para comprobar si el servidor aplicó el cambio."
                        } else error.toUiMessage(),
                        feedback = null,
                    )
                },
            )
        }
    }
}
