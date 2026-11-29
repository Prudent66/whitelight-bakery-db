package com.whitelight.bakery.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.whitelight.bakery.BakeryAppContainer
import com.whitelight.bakery.shared.AttendanceRecord
import com.whitelight.bakery.shared.BakeryException
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.Employee
import com.whitelight.bakery.shared.FactoryInfo
import com.whitelight.bakery.shared.InterFactoryTransfer
import com.whitelight.bakery.shared.InventoryBalance
import com.whitelight.bakery.shared.Item
import com.whitelight.bakery.shared.PayrollItem
import com.whitelight.bakery.shared.PayrollRun
import com.whitelight.bakery.shared.StockLedgerEntry
import com.whitelight.bakery.shared.WarehouseInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Holds UI state for the Android app; all network calls use the signed-in JWT. */
class BakeryAppState(private val scope: CoroutineScope) {
    private val repository = BakeryAppContainer.repository

    val hasConfig: Boolean get() = BakeryAppContainer.hasConfig

    var isSignedIn by mutableStateOf(false)
        private set
    var role by mutableStateOf<BakeryRole?>(null)
        private set
    var email by mutableStateOf<String?>(null)
        private set
    var displayName by mutableStateOf<String?>(null)
        private set

    val isOwner: Boolean get() = role == BakeryRole.OWNER
    val canUseWorkforceTools: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER
    val canApprovePayroll: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER
    val canUseStockTools: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR ||
        role == BakeryRole.STORE_KEEPER
    val canApproveTransfers: Boolean get() = role == BakeryRole.OWNER

    var factories by mutableStateOf<List<FactoryInfo>>(emptyList())
        private set
    var employees by mutableStateOf<List<Employee>>(emptyList())
        private set
    var attendance by mutableStateOf<List<AttendanceRecord>>(emptyList())
        private set
    var payrollRuns by mutableStateOf<List<PayrollRun>>(emptyList())
        private set
    var payrollItems by mutableStateOf<List<PayrollItem>>(emptyList())
        private set
    var items by mutableStateOf<List<Item>>(emptyList())
        private set
    var warehouses by mutableStateOf<List<WarehouseInfo>>(emptyList())
        private set
    var balances by mutableStateOf<List<InventoryBalance>>(emptyList())
        private set
    var ledger by mutableStateOf<List<StockLedgerEntry>>(emptyList())
        private set
    var transfers by mutableStateOf<List<InterFactoryTransfer>>(emptyList())
        private set

    var selectedFactoryId by mutableStateOf<String?>(null)
        private set
    var attendanceDate by mutableStateOf(today())
        private set
    var payrollMonth by mutableStateOf(currentMonth())
        private set

    var isLoading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun signIn(email: String, password: String, onComplete: (String?) -> Unit) {
        scope.launch {
            isLoading = true
            try {
                repository.signIn(email, password)
                role = repository.session.role
                this.email = repository.session.email
                displayName = repository.session.fullName
                selectedFactoryId = if (role == BakeryRole.OWNER) null else repository.session.factoryId
                isSignedIn = true
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isLoading = false
            }
        }
    }

    fun signOut(onComplete: () -> Unit) {
        scope.launch {
            try {
                repository.signOut()
            } catch (_: Exception) {
                // Local state is cleared even when the network call fails.
            }
            isSignedIn = false
            role = null
            email = null
            displayName = null
            factories = emptyList()
            employees = emptyList()
            attendance = emptyList()
            payrollRuns = emptyList()
            payrollItems = emptyList()
            items = emptyList()
            warehouses = emptyList()
            balances = emptyList()
            ledger = emptyList()
            transfers = emptyList()
            selectedFactoryId = null
            message = null
            onComplete()
        }
    }

    suspend fun load() {
        if (!repository.isSignedIn()) return
        isLoading = true
        try {
            factories = repository.listFactories()
            if (role != BakeryRole.OWNER && selectedFactoryId == null) {
                selectedFactoryId = repository.session.factoryId
            }
            employees = repository.listEmployees(selectedFactoryId)
            attendance = repository.listAttendance(selectedFactoryId, attendanceDate)
            payrollRuns = repository.listPayrollRuns(selectedFactoryId, payrollMonth)
            payrollItems = repository.listPayrollItems(selectedFactoryId)
            if (canUseStockTools) {
                items = repository.listItems()
                warehouses = repository.listWarehouses()
                balances = repository.listInventoryBalances(selectedFactoryId)
                ledger = repository.listStockLedger(selectedFactoryId)
                transfers = repository.listTransfers()
            }
            message = null
        } catch (e: BakeryException) {
            message = e.message
        } finally {
            isLoading = false
        }
    }

    fun selectFactory(factoryId: String?) {
        selectedFactoryId = factoryId
        scope.launch { load() }
    }

    fun setAttendanceDate(value: String) {
        attendanceDate = value
        scope.launch { load() }
    }

    fun setPayrollMonth(value: String) {
        payrollMonth = if (value.length == 7) "$value-01" else value
        scope.launch { load() }
    }

    fun markAttendance(
        employee: Employee,
        status: String,
        notes: String? = null,
        onComplete: (String?) -> Unit,
    ) {
        scope.launch {
            try {
                val factoryId = employee.factoryId
                repository.markAttendance(employee.id, factoryId, attendanceDate, status, notes)
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            }
        }
    }

    fun approvePayrollRun(runId: String, onComplete: (String?) -> Unit) {
        scope.launch {
            try {
                repository.approvePayrollRun(runId)
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            }
        }
    }

    fun createTransfer(
        itemId: String,
        quantity: Double,
        sourceWarehouseId: String,
        destinationWarehouseId: String,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) {
        scope.launch {
            try {
                repository.createTransfer(
                    itemId, quantity, sourceWarehouseId, destinationWarehouseId, notes,
                )
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            }
        }
    }

    fun approveTransfer(transferId: String, onComplete: (String?) -> Unit) =
        transferAction(onComplete) { repository.approveTransfer(transferId) }

    fun dispatchTransfer(transferId: String, onComplete: (String?) -> Unit) =
        transferAction(onComplete) { repository.dispatchTransfer(transferId) }

    fun receiveTransfer(transferId: String, onComplete: (String?) -> Unit) =
        transferAction(onComplete) { repository.receiveTransfer(transferId) }

    fun cancelTransfer(transferId: String, onComplete: (String?) -> Unit) =
        transferAction(onComplete) { repository.cancelTransfer(transferId) }

    private fun transferAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            }
        }
    }

    fun clearMessage() {
        message = null
    }

    companion object {
        private fun today(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        private fun currentMonth(): String =
            SimpleDateFormat("yyyy-MM", Locale.US).format(Date()) + "-01"
    }
}
