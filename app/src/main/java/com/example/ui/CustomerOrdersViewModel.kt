package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.CustomerOrderStatus
import com.example.data.repository.CustomerOrderRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CustomerOrdersUiState(
    val orders: List<CustomerOrderEntity> = emptyList(),
    val filteredOrders: List<CustomerOrderEntity> = emptyList(),
    val selectedStatusFilter: CustomerOrderStatus? = null,
    val searchQuery: String = "",
    val totalOrderCount: Int = 0,
    val totalQuantity: Int = 0,
    val pendingCount: Int = 0,
    val deliveredCount: Int = 0,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null
)

class CustomerOrdersViewModel(
    application: Application,
    private val repository: CustomerOrderRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = CustomerOrderRepository(AppDatabase.getDatabase(application).customerOrderDao())
    )

    private val _selectedStatusFilter = MutableStateFlow<CustomerOrderStatus?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _feedbackMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CustomerOrdersUiState> = combine(
        repository.allOrders,
        _selectedStatusFilter,
        _searchQuery,
        _feedbackMessage,
        _errorMessage
    ) { allOrders, statusFilter, query, feedback, error ->
        val normalizedQuery = query.trim().lowercase()
        val filtered = allOrders.filter { order ->
            val matchesStatus = statusFilter == null || order.parsedStatus == statusFilter
            val matchesQuery = normalizedQuery.isBlank() ||
                order.customerName.lowercase().contains(normalizedQuery) ||
                order.productName.lowercase().contains(normalizedQuery) ||
                order.notes.lowercase().contains(normalizedQuery) ||
                order.parsedStatus.displayLabel.lowercase().contains(normalizedQuery)
            matchesStatus && matchesQuery
        }

        CustomerOrdersUiState(
            orders = allOrders,
            filteredOrders = filtered,
            selectedStatusFilter = statusFilter,
            searchQuery = query,
            totalOrderCount = allOrders.size,
            totalQuantity = allOrders.sumOf { it.productQuantity },
            pendingCount = allOrders.count { it.parsedStatus == CustomerOrderStatus.PENDING },
            deliveredCount = allOrders.count { it.parsedStatus == CustomerOrderStatus.DELIVERED },
            feedbackMessage = feedback,
            errorMessage = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CustomerOrdersUiState()
    )

    fun setStatusFilter(status: CustomerOrderStatus?) {
        _selectedStatusFilter.value = status
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun createOrder(
        customerName: String,
        productName: String,
        productQuantity: Int,
        orderDate: Long = System.currentTimeMillis(),
        status: CustomerOrderStatus = CustomerOrderStatus.PENDING,
        notes: String = "",
        onSuccess: (CustomerOrderEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            val result = repository.createOrder(
                customerName = customerName,
                productName = productName,
                productQuantity = productQuantity,
                orderDate = orderDate,
                status = status,
                notes = notes
            )
            result.onSuccess { created ->
                _feedbackMessage.value = "Order #${created.id} saved for ${created.customerName} (${created.productQuantity} qty)"
                onSuccess(created)
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Unable to create order"
            }
        }
    }

    fun updateOrderStatus(orderId: Long, newStatus: CustomerOrderStatus) {
        viewModelScope.launch {
            repository.updateOrderStatus(orderId, newStatus)
            _feedbackMessage.value = "Order #$orderId marked as ${newStatus.displayLabel}"
        }
    }

    fun deleteOrder(orderId: Long) {
        viewModelScope.launch {
            repository.deleteOrder(orderId)
            _feedbackMessage.value = "Order #$orderId removed"
        }
    }

    fun clearMessages() {
        _feedbackMessage.value = null
        _errorMessage.value = null
    }
}
