package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Category
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Product
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class InventoryFilters(val query: String = "", val category: Long? = null, val low: Boolean = false)

internal class InventoryViewModel(
    private val repository: Control360Repository,
    low: Boolean = false,
) : PagedViewModel<InventoryFilters, Product>(InventoryFilters(low = low), { filters, page ->
    repository.products(filters.query.trim(), filters.category, filters.low, page)
}) {
    private val _categories = MutableStateFlow<Content<List<Category>>>(Content.Loading)
    val categories = _categories.asStateFlow()

    init { loadCategories() }

    fun loadCategories() {
        _categories.value = Content.Loading
        viewModelScope.launch {
            _categories.value = attempt { repository.categories() }.toContent()
        }
    }
}

internal class ProductViewModel(private val repository: Control360Repository, private val id: Long) :
    DetailViewModel<Product>({ repository.product(id) }) {

    fun adjust(delta: Int, reason: String) {
        change("Movimiento registrado.") { current ->
            if (delta == 0 || reason.isBlank()) throw OperationError("Indica una cantidad y el motivo.")
            val movement = repository.adjustStock(id, delta, reason)
            current.copy(stock = movement.balance, updated = movement.created.ifBlank { current.updated })
        }
    }
}

internal class ScannerViewModel(private val repository: Control360Repository) : ViewModel() {
    private val _result = MutableStateFlow<Content<Product>?>(null)
    val result = _result.asStateFlow()
    private var search: Job? = null

    fun scan(code: String) {
        search?.cancel()
        _result.value = Content.Loading
        search = viewModelScope.launch {
            _result.value = attempt { repository.scan(code) }.toContent()
        }
    }
}
