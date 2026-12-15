package dev.josh.helferle.feature.shopping.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.ProductGroup
import dev.josh.helferle.feature.shopping.price.productGroups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_TIMEOUT_MS = 5_000L

data class ProductsUiState(
    val shops: List<Shop> = emptyList(),
    /** The shop the list is limited to, or null for all. */
    val shopId: String? = null,
    val groups: List<ProductGroup> = emptyList(),
    val loading: Boolean = true,
    /** Why the last change was refused, for example a name that already exists. */
    val error: String? = null,
)

/** Shows the price book as groups of products, all or by shop, and edits or deletes a product. */
class ProductsViewModel(
    private val shopping: ShoppingUseCases,
) : ViewModel() {
    private val shopFilter = MutableStateFlow<String?>(null)
    private val error = MutableStateFlow<String?>(null)

    val state: StateFlow<ProductsUiState> =
        combine(shopping.observePriceBook(), shopping.observeShops(), shopFilter, error) { book, shops, shopId, error ->
            // A shop that was deleted meanwhile no longer filters.
            val active = shopId?.takeIf { id -> shops.any { it.id == id } }
            ProductsUiState(shops, active, productGroups(book, active), loading = false, error = error)
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ProductsUiState())

    fun showShop(shopId: String?) {
        shopFilter.value = shopId
    }

    fun update(
        id: String,
        name: String,
        group: String,
        packSize: PackSize?,
    ) {
        error.value = null
        viewModelScope.launch {
            try {
                shopping.updateProduct(id, name, group, packSize)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: IllegalArgumentException) {
                error.value = e.message
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { shopping.deleteProduct(id) }
    }

    fun restore(id: String) {
        viewModelScope.launch { shopping.restoreProduct(id) }
    }

    /** Soft deletes several products. One undo ([restoreAll]) brings them all back. */
    fun deleteAll(ids: List<String>) {
        viewModelScope.launch { ids.forEach { shopping.deleteProduct(it) } }
    }

    fun restoreAll(ids: List<String>) {
        viewModelScope.launch { ids.forEach { shopping.restoreProduct(it) } }
    }

    fun dismissError() {
        error.value = null
    }
}
