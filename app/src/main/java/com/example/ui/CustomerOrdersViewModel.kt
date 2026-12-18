package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.UserDao
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.CustomerOrderStatus
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.CustomerOrderRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CustomerOrdersUiState(
    val orders: List<CustomerOrderEntity> = emptyList(),
    val filteredOrders: List<CustomerOrderEntity> = emptyList(),
    val availableStaff: List<UserEntity> = emptyList(),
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
    private val repository: CustomerOrderRepository,
    private val userDao: UserDao? = null
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = CustomerOrderRepository(
            customerOrderDao = AppDatabase.getDatabase(application).customerOrderDao(),
            syncOutboxDao = AppDatabase.getDatabase(application).syncOutboxDao()
        ),
        userDao = AppDatabase.getDatabase(application).userDao()
    )

    private val _selectedStatusFilter = MutableStateFlow<CustomerOrderStatus?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _feedbackMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val staffUsersFlow: Flow<List<UserEntity>> = userDao?.getAllUsersFlow() ?: flowOf(emptyList())

    private val baseOrdersAndFilterFlow = combine(
        repository.allOrders,
        _selectedStatusFilter,
        _searchQuery,
        staffUsersFlow
    ) { allOrders, statusFilter, query, allUsers ->
        val activeStaff = allUsers.filter { it.isActive && it.role == UserRole.STAFF }
        val normalizedQuery = query.trim().lowercase()
        val filtered = allOrders.filter { order ->
            val matchesStatus = statusFilter == null || order.parsedStatus == statusFilter
            val matchesQuery = normalizedQuery.isBlank() ||
                order.customerName.lowercase().contains(normalizedQuery) ||
                order.productName.lowercase().contains(normalizedQuery) ||
                order.notes.lowercase().contains(normalizedQuery) ||
                order.assignedStaffName.lowercase().contains(normalizedQuery) ||
                order.parsedStatus.displayLabel.lowercase().contains(normalizedQuery)
            matchesStatus && matchesQuery
        }
        Triple(allOrders, filtered, activeStaff)
    }

    val uiState: StateFlow<CustomerOrdersUiState> = combine(
        baseOrdersAndFilterFlow,
        _selectedStatusFilter,
        _searchQuery,
        _feedbackMessage,
        _errorMessage
    ) { (allOrders, filtered, activeStaff), statusFilter, query, feedback, error ->
        CustomerOrdersUiState(
            orders = allOrders,
            filteredOrders = filtered,
            availableStaff = activeStaff,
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
        createdByStaffId: String = "",
        assignedStaffId: String = "",
        assignedStaffName: String = "",
        onSuccess: (CustomerOrderEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            val currentUid = runCatching { Firebase.auth.currentUser?.uid.orEmpty() }.getOrDefault("")
            val result = repository.createOrder(
                customerName = customerName,
                productName = productName,
                productQuantity = productQuantity,
                orderDate = orderDate,
                status = status,
                notes = notes,
                createdByUid = currentUid,
                createdByStaffId = createdByStaffId,
                assignedStaffId = assignedStaffId,
                assignedStaffName = assignedStaffName
            )
            result.onSuccess { created ->
                _feedbackMessage.value = "Order #${created.id} saved for ${created.customerName} (${created.productQuantity} qty)"
                onSuccess(created)
                flushOutboxQuietly()
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Unable to create order"
            }
        }
    }

    fun assignOrder(orderId: Long, assignedStaffId: String, assignedStaffName: String) {
        viewModelScope.launch {
            repository.assignOrderToStaff(
                orderId = orderId,
                assignedStaffId = assignedStaffId,
                assignedStaffName = assignedStaffName
            )
            _feedbackMessage.value = if (assignedStaffName.isNotBlank()) {
                "Order #$orderId assigned to $assignedStaffName"
            } else {
                "Order #$orderId unassigned"
            }
            flushOutboxQuietly()
        }
    }

    fun updateOrderStatus(orderId: Long, newStatus: CustomerOrderStatus) {
        viewModelScope.launch {
            repository.updateOrderStatus(orderId, newStatus)
            _feedbackMessage.value = "Order #$orderId marked as ${newStatus.displayLabel}"
            flushOutboxQuietly()
        }
    }

    fun deleteOrder(orderId: Long) {
        viewModelScope.launch {
            repository.deleteOrder(orderId)
            _feedbackMessage.value = "Order #$orderId removed"
            flushOutboxQuietly()
        }
    }

    private fun flushOutboxQuietly() {
        viewModelScope.launch {
            runCatching {
                com.example.data.firestore.OutboxReplayProcessor.flushPendingOutbox(getApplication())
            }
        }
    }

    fun clearMessages() {
        _feedbackMessage.value = null
        _errorMessage.value = null
    }
}
