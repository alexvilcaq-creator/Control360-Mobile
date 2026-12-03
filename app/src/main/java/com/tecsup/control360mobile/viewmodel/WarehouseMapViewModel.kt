package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.Read
import com.tecsup.control360mobile.domain.WarehouseLocation
import com.tecsup.control360mobile.domain.WarehouseProduct
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class WarehouseMapViewModel(
    private val repository: Control360Repository,
    private val initialLocation: Long?,
    private val initialLocationLabel: String? = null,
) : ViewModel() {
    val opensAtShelf = initialLocation != null || initialLocationLabel != null
    private val _locations = MutableStateFlow<Content<List<WarehouseLocation>>>(Content.Loading)
    val locations = _locations.asStateFlow()
    private val _catalog = MutableStateFlow<Content<WarehouseCatalog>>(Content.Loading)
    val catalog = _catalog.asStateFlow()
    private val _selectedId = MutableStateFlow(initialLocation)
    val selectedId = _selectedId.asStateFlow()
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    val matches = combine(query, catalog) { query, catalog ->
        val products = (catalog as? Content.Ready)?.data
        if (query.isBlank() || products == null) emptyList()
        else withContext(Dispatchers.Default) { products.search(query) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var locationsJob: Job? = null
    private var catalogJob: Job? = null
    private var choseLocation = false

    init { refresh() }

    fun refresh() {
        loadLocations()
        loadCatalog()
    }

    fun loadLocations() {
        if (locationsJob?.isActive == true) return
        _locations.value = Content.Loading
        locationsJob = viewModelScope.launch {
            val result = attempt {
                withContext(Dispatchers.Default) {
                    val result = repository.warehouseLocations()
                    Read(result.value.distinctBy(WarehouseLocation::id), result.cachedAt)
                }
            }.toContent()
            if (result is Content.Ready && opensAtShelf && !choseLocation) {
                _selectedId.value = resolveOrderShelf(result.data, initialLocation, initialLocationLabel)?.id
            }
            _locations.value = result
        }
    }

    fun loadCatalog() {
        if (catalogJob?.isActive == true) return
        _catalog.value = Content.Loading
        catalogJob = viewModelScope.launch {
            _catalog.value = attempt {
                withContext(Dispatchers.Default) { Read(WarehouseCatalog(repository.warehouseProducts())) }
            }.toContent()
        }
    }

    fun search(value: String) { _query.value = value }

    fun select(id: Long) {
        choseLocation = true
        _selectedId.value = id
    }
}

internal fun resolveOrderShelf(locations: List<WarehouseLocation>, id: Long?, label: String?): WarehouseLocation? =
    locations.firstOrNull { it.id == id } ?: label?.let { name ->
        locations.singleOrNull { it.matchesLabel(name) }
    }

internal class WarehouseCatalog(products: List<WarehouseProduct>) {
    private val searchIndex = products.distinctBy(WarehouseProduct::id)
        .map { Entry(it.name.searchKey(), it.sku.searchKey(), it) }.sortedBy(Entry::name)
    private val byLocation = searchIndex.map(Entry::product).groupBy(WarehouseProduct::locationId)

    fun at(locationId: Long): List<WarehouseProduct> = byLocation[locationId].orEmpty()

    fun search(query: String): List<WarehouseProduct> {
        val term = query.searchKey()
        if (term.isEmpty()) return emptyList()
        return searchIndex.filter { term in it.name || term in it.sku }
            .sortedByDescending { it.sku == term }.map { it.product }
    }

    private data class Entry(val name: String, val sku: String, val product: WarehouseProduct)
}

private val accents = Regex("\\p{M}+")

private fun String.searchKey() = Normalizer.normalize(trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(accents, "")
