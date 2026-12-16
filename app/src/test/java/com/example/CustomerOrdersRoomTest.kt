package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CustomerOrderStatus
import com.example.data.repository.CustomerOrderRepository
import com.example.ui.CustomerOrdersViewModel
import com.example.ui.screens.CustomerOrdersScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CustomerOrdersRoomTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var repository: CustomerOrderRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CustomerOrderRepository(database.customerOrderDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `Room DAO and Repository persist, filter, update status, and delete customer orders`() = runBlocking {
        val invalidName = repository.createOrder(
            customerName = "   ",
            productName = "Arokya Milk",
            productQuantity = 5
        )
        assertTrue(invalidName.isFailure)

        val invalidQty = repository.createOrder(
            customerName = "Sri Murugan Dairy",
            productName = "Arokya Milk",
            productQuantity = 0
        )
        assertTrue(invalidQty.isFailure)

        val order1 = repository.createOrder(
            customerName = "Sri Murugan Dairy",
            productName = "Arokya Standardised Milk 500ml",
            productQuantity = 12,
            orderDate = 1_763_600_000_000L,
            status = CustomerOrderStatus.PENDING,
            notes = "Morning 6 AM drop"
        ).getOrThrow()

        val order2 = repository.createOrder(
            customerName = "Balaji Super Mart",
            productName = "Arokya Farm Fresh Curd 400g",
            productQuantity = 6,
            orderDate = 1_763_700_000_000L,
            status = CustomerOrderStatus.DELIVERED
        ).getOrThrow()

        val all = repository.allOrders.first()
        assertEquals(2, all.size)
        // Sorted by orderDate DESC
        assertEquals(order2.id, all[0].id)
        assertEquals(order1.id, all[1].id)
        assertEquals("Sri Murugan Dairy", all[1].customerName)
        assertEquals(12, all[1].productQuantity)
        assertEquals(CustomerOrderStatus.PENDING, all[1].parsedStatus)

        val pendingOnly = repository.getOrdersByStatus(CustomerOrderStatus.PENDING).first()
        assertEquals(1, pendingOnly.size)
        assertEquals(order1.id, pendingOnly.first().id)

        repository.updateOrderStatus(order1.id, CustomerOrderStatus.CONFIRMED)
        val updated = repository.getOrderById(order1.id)
        assertEquals(CustomerOrderStatus.CONFIRMED, updated?.parsedStatus)

        repository.deleteOrder(order2.id)
        assertEquals(1, repository.allOrders.first().size)
    }

    @Test
    fun `CustomerOrdersScreen lists empty state and creates a new Room-persisted order via dialog`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CustomerOrdersViewModel(app, repository)

        composeRule.setContent {
            CustomerOrdersScreen(
                onBack = {},
                viewModel = viewModel
            )
        }

        composeRule.onNodeWithTag("customer_orders_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("fab_create_customer_order").performClick()
        composeRule.onNodeWithTag("dialog_create_customer_order").assertIsDisplayed()

        composeRule.onNodeWithTag("input_customer_name").performTextInput("Lakshmi Milk Point")
        composeRule.onNodeWithTag("input_product_quantity").performTextClearance()
        composeRule.onNodeWithTag("input_product_quantity").performTextInput("8")
        composeRule.onNodeWithTag("status_chip_CONFIRMED").performClick()
        composeRule.onNodeWithTag("btn_save_customer_order").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runBlocking { repository.allOrders.first().isNotEmpty() }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Lakshmi Milk Point").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Qty: 8").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Confirmed").performScrollTo().assertIsDisplayed()
    }
}
