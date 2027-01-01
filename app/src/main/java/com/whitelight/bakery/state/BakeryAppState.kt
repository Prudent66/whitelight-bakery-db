package com.whitelight.bakery.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import com.whitelight.bakery.BakeryAppContainer
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.canApproveProductionMaterials as roleCanApproveProductionMaterials
import com.whitelight.bakery.shared.canIssueProductionMaterials as roleCanIssueProductionMaterials
import com.whitelight.bakery.shared.canApproveProductionOutputToSales as roleCanApproveProductionOutputToSales
import com.whitelight.bakery.shared.canIssueProductionOutputToSales as roleCanIssueProductionOutputToSales
import com.whitelight.bakery.shared.isSalesManagerRole
import com.whitelight.bakery.shared.canUseStockTools as roleCanUseStockTools
import com.whitelight.bakery.shared.canUseTransfers as roleCanUseTransfers
import com.whitelight.bakery.shared.isStockForbiddenForRole
import com.whitelight.bakery.shared.paymentOverpaymentError
import com.whitelight.bakery.shared.remainingPaymentBalance
import com.whitelight.bakery.shared.AttendanceRecord
import com.whitelight.bakery.shared.AuditLogEntry
import com.whitelight.bakery.shared.BakeryException
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.BatchSummary
import com.whitelight.bakery.shared.Customer
import com.whitelight.bakery.shared.CustomerBalance
import com.whitelight.bakery.shared.CompanySnapshot
import com.whitelight.bakery.shared.CompliancePenalty
import com.whitelight.bakery.shared.Delivery
import com.whitelight.bakery.shared.DeliveryLineInput
import com.whitelight.bakery.shared.Employee
import com.whitelight.bakery.shared.FactoryInfo
import com.whitelight.bakery.shared.FactorySnapshot
import com.whitelight.bakery.shared.GoodsReceipt
import com.whitelight.bakery.shared.InterFactoryTransfer
import com.whitelight.bakery.shared.InventoryBalance
import com.whitelight.bakery.shared.Item
import com.whitelight.bakery.shared.LowStockAlert
import com.whitelight.bakery.shared.ModulePermission
import com.whitelight.bakery.shared.ModuleRestriction
import com.whitelight.bakery.shared.PenaltyRule
import com.whitelight.bakery.shared.ProductionBatch
import com.whitelight.bakery.shared.ProductionConsumption
import com.whitelight.bakery.shared.ProductionMaterialBalance
import com.whitelight.bakery.shared.ProductionMaterialIssue
import com.whitelight.bakery.shared.ProductionToSalesBalance
import com.whitelight.bakery.shared.ProductionToSalesIssue
import com.whitelight.bakery.shared.ProductionOutput
import com.whitelight.bakery.shared.ProductionWaste
import com.whitelight.bakery.shared.PayrollItem
import com.whitelight.bakery.shared.PayrollRun
import com.whitelight.bakery.shared.PoItemInput
import com.whitelight.bakery.shared.PurchaseOrder
import com.whitelight.bakery.shared.PurchaseOrderItem
import com.whitelight.bakery.shared.PurchaseOrderLineCorrectionInput
import com.whitelight.bakery.shared.ReceiptLineInput
import com.whitelight.bakery.shared.Recipe
import com.whitelight.bakery.shared.RecipeIngredient
import com.whitelight.bakery.shared.RecipeIngredientInput
import com.whitelight.bakery.shared.RecordEditGrant
import com.whitelight.bakery.shared.RecordEditPermission
import com.whitelight.bakery.shared.SalesOrder
import com.whitelight.bakery.shared.SalesOrderItem
import com.whitelight.bakery.shared.SalesOrderItemInput
import com.whitelight.bakery.shared.SalesPayment
import com.whitelight.bakery.shared.StockLedgerEntry
import com.whitelight.bakery.shared.Supplier
import com.whitelight.bakery.shared.UserProfileInfo
import com.whitelight.bakery.shared.SupplierBalance
import com.whitelight.bakery.shared.SupplierPayment
import com.whitelight.bakery.shared.TopDistributor
import com.whitelight.bakery.shared.WarehouseInfo
import com.whitelight.bakery.shared.WasteLineInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Holds UI state for the Android app; all network calls use the signed-in JWT. */
class BakeryAppState(private val scope: CoroutineScope) {
    private val repository = BakeryAppContainer.repository

    /**
     * Ticking clock so Edit controls disappear exactly when a 5-60 minute grant
     * expires. The same loop periodically re-reads permissions so an owner
     * revoke reaches staff screens without a manual refresh.
     */
    var permissionClockMillis by mutableStateOf(System.currentTimeMillis())
        private set

    init {
        scope.launch {
            var tick = 0
            while (true) {
                // The clock ticks every second so an expiring 5-60 minute grant
                // hides Edit controls within a second. Permissions are re-read
                // every five seconds so an owner revoke reaches staff screens
                // almost immediately; the backend rejects revoked grants too.
                delay(1_000)
                permissionClockMillis = System.currentTimeMillis()
                tick += 1
                if (tick % 5 == 0 && isSignedIn && isApproved && !isRemoved) {
                    try {
                        val refreshed = repository.myRecordEditPermissions(selectedFactoryId)
                        val refreshedModules = repository.listModulePermissions()
                        if (isSignedIn && isApproved && !isRemoved) {
                            myRecordEditPermissions = refreshed
                            modulePermissions = refreshedModules
                        }
                    } catch (_: Exception) {
                        // Keep the last known permissions if the background refresh fails.
                    }
                }
            }
        }
    }

    val hasConfig: Boolean get() = BakeryAppContainer.hasConfig

    var isSignedIn by mutableStateOf(false)
        private set
    var isApproved by mutableStateOf(false)
        private set
    var isRemoved by mutableStateOf(false)
        private set
    var allFactories by mutableStateOf(false)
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
    val canCreatePayrollRun: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER
    val canUseStockTools: Boolean get() = roleCanUseStockTools(role)
    /** Transfers are strictly for the owner and store keeper unless the stock module is explicitly granted. */
    val canUseTransfers: Boolean get() = roleCanUseTransfers(role)
    val canApproveTransfers: Boolean get() = role == BakeryRole.OWNER
    val canUsePurchasing: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.STORE_KEEPER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER
    val canCreatePurchaseOrders: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.STORE_KEEPER
    val canApprovePurchaseOrders: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER
    val canRecordSupplierPayments: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER
    val canUseSales: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER
    val canCreateCustomers: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER
    val canCreateSalesOrders: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER
    val canConfirmSalesOrders: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER
    val canRecordSalesPayments: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER
    val canUseProduction: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR ||
        role == BakeryRole.STORE_KEEPER
    val canManageProduction: Boolean get() = role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR
    /**
     * The owner, store keeper, and assigned factory manager may send store
     * stock to production. This deliberately does NOT require the production
     * module flag: the store keeper/factory manager dispatches from the Stock
     * module and the server helper can_issue_production_materials() has no
     * module gate for those roles.
     */
    val canIssueProductionMaterials: Boolean
        get() = roleCanIssueProductionMaterials(role)
    /** The production supervisor, assigned factory manager, or owner may receive/approve that stock. */
    val canApproveProductionMaterials: Boolean
        get() = roleCanApproveProductionMaterials(role) && isModuleAllowed(AppModules.PRODUCTION)

    /** True when a store keeper or assigned factory manager may dispatch raw materials for [factoryId]. */
    fun canIssueProductionMaterialsFor(factoryId: String?): Boolean {
        if (!canIssueProductionMaterials) return false
        if (isOwner) return true
        val assignedFactory = repository.session.factoryId ?: return false
        if (role == BakeryRole.FACTORY_MANAGER) {
            return factoryId != null && assignedFactory == factoryId
        }
        return factoryId == null || assignedFactory == factoryId
    }

    /**
     * Production Supervisor, assigned Factory Manager, or owner may send
     * finished production output to the Sales Manager. No module gate: the
     * server helper can_issue_production_to_sales() is role + factory scoped.
     */
    val canIssueProductionOutputToSales: Boolean
        get() = roleCanIssueProductionOutputToSales(role)
    /** Sales Manager (`sales_delivery_officer`), assigned Factory Manager, or owner may approve. */
    val canApproveProductionOutputToSales: Boolean
        get() = roleCanApproveProductionOutputToSales(role)
    /** True for the roles that take part in the production -> sales handoff. */
    val canViewProductionToSales: Boolean
        get() = canIssueProductionOutputToSales || canApproveProductionOutputToSales

    /** True when the signed-in user may send production output for [factoryId]. */
    fun canIssueProductionOutputToSalesFor(factoryId: String?): Boolean {
        if (!canIssueProductionOutputToSales) return false
        if (isOwner) return true
        val assignedFactory = repository.session.factoryId ?: return false
        if (role == BakeryRole.FACTORY_MANAGER) {
            return factoryId != null && assignedFactory == factoryId
        }
        return factoryId == null || assignedFactory == factoryId
    }

    /** Owners and approved all-factories staff may choose the factory scope. */
    val canSelectAllFactories: Boolean get() = isOwner ||
        (allFactories && !isSalesManagerRole(role) && role != BakeryRole.FACTORY_MANAGER)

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
    var suppliers by mutableStateOf<List<Supplier>>(emptyList())
        private set
    var purchaseOrders by mutableStateOf<List<PurchaseOrder>>(emptyList())
        private set
    var purchaseOrderItems by mutableStateOf<List<PurchaseOrderItem>>(emptyList())
        private set
    var goodsReceipts by mutableStateOf<List<GoodsReceipt>>(emptyList())
        private set
    var supplierPayments by mutableStateOf<List<SupplierPayment>>(emptyList())
        private set
    var supplierBalances by mutableStateOf<List<SupplierBalance>>(emptyList())
        private set
    var customers by mutableStateOf<List<Customer>>(emptyList())
        private set
    var salesOrders by mutableStateOf<List<SalesOrder>>(emptyList())
        private set
    var salesOrderItems by mutableStateOf<List<SalesOrderItem>>(emptyList())
        private set
    var salesPayments by mutableStateOf<List<SalesPayment>>(emptyList())
        private set
    var deliveries by mutableStateOf<List<Delivery>>(emptyList())
        private set
    var customerBalances by mutableStateOf<List<CustomerBalance>>(emptyList())
        private set
    var topDistributors by mutableStateOf<List<TopDistributor>>(emptyList())
        private set
    var recipes by mutableStateOf<List<Recipe>>(emptyList())
        private set
    var recipeIngredients by mutableStateOf<List<RecipeIngredient>>(emptyList())
        private set
    var productionBatches by mutableStateOf<List<ProductionBatch>>(emptyList())
        private set
    var productionConsumptions by mutableStateOf<List<ProductionConsumption>>(emptyList())
        private set
    var productionOutputs by mutableStateOf<List<ProductionOutput>>(emptyList())
        private set
    var productionWaste by mutableStateOf<List<ProductionWaste>>(emptyList())
        private set
    /** Production-only raw material balance, separate from the store balance (023). */
    var productionMaterialBalances by mutableStateOf<List<ProductionMaterialBalance>>(emptyList())
        private set
    /** Store -> production issue receipts shared by the store keeper and supervisor. */
    var productionMaterialIssues by mutableStateOf<List<ProductionMaterialIssue>>(emptyList())
        private set
    /** Production -> sales finished-output balance visible to the Sales Manager. */
    var productionToSalesBalances by mutableStateOf<List<ProductionToSalesBalance>>(emptyList())
        private set
    /** Production -> sales receipts shared by the production supervisor and Sales Manager. */
    var productionToSalesIssues by mutableStateOf<List<ProductionToSalesIssue>>(emptyList())
        private set
    var batchSummaries by mutableStateOf<List<BatchSummary>>(emptyList())
        private set
    var factorySnapshots by mutableStateOf<List<FactorySnapshot>>(emptyList())
        private set
    var companySnapshot by mutableStateOf<CompanySnapshot?>(null)
        private set
    var lowStockAlerts by mutableStateOf<List<LowStockAlert>>(emptyList())
        private set
    var auditLogs by mutableStateOf<List<AuditLogEntry>>(emptyList())
        private set
    var manageableProfiles by mutableStateOf<List<UserProfileInfo>>(emptyList())
        private set
    var modulePermissions by mutableStateOf<List<ModulePermission>>(emptyList())
        private set
    var penaltyRules by mutableStateOf<List<PenaltyRule>>(emptyList())
        private set
    var penalties by mutableStateOf<List<CompliancePenalty>>(emptyList())
        private set
    var moduleRestrictions by mutableStateOf<List<ModuleRestriction>>(emptyList())
        private set
    var recordEditGrants by mutableStateOf<List<RecordEditGrant>>(emptyList())
        private set

    /** Active temporary edit permissions for the signed-in user, keyed by record type. */
    var myRecordEditPermissions by mutableStateOf<Map<String, RecordEditPermission>>(emptyMap())
        private set

    /** Owner, assigned factory manager, or an active unexpired temporary grant for this record type. */
    fun canEditRecord(recordType: String): Boolean {
        if (isOwner) return true
        if (role == BakeryRole.FACTORY_MANAGER) {
            val assignedFactory = repository.session.factoryId ?: return false
            return selectedFactoryId == null || selectedFactoryId == assignedFactory
        }
        val permission = myRecordEditPermissions[recordType] ?: return false
        if (!permission.allowed) return false
        val expiresAt = permission.expiresAtMs ?: return true
        return permissionClockMillis < expiresAt
    }

    fun isModuleAllowed(module: String): Boolean {
        if (isOwner) return true
        // The Sales Manager role only ever sees the Sales module; every other
        // module is hidden even when an owner module grant exists.
        if (isSalesManagerRole(role) && module != AppModules.SALES) return false
        if (module == AppModules.STOCK && isStockForbiddenForRole(role)) return false
        return modulePermissions.firstOrNull { it.module == module }?.allowed ?: true
    }

    /** True when the owner explicitly set this module to `allowed` for this user. */
    fun isModuleGranted(module: String): Boolean {
        if (isOwner) return true
        if (module == AppModules.STOCK && isStockForbiddenForRole(role)) return false
        return modulePermissions.firstOrNull { it.module == module }?.granted ?: false
    }

    /** A blocked module stays hidden and inaccessible even when granted. */
    fun isModuleBlocked(module: String): Boolean =
        !isOwner && modulePermissions.firstOrNull { it.module == module }?.allowed == false

    /**
     * Visibility/access rule for a navigation module (Issue 3): blocked always
     * wins, otherwise the role default or an explicit owner `allowed` override
     * makes the destination visible and usable. Production Supervisors are
     * hard-denied Stock/Ledger/Transfers regardless of module override rows.
     */
    fun canAccessModule(module: String, roleAllows: Boolean): Boolean {
        if (isOwner) return true
        // Sales Manager scope: Sales dashboard + production output balance and
        // receipts only. Stock, ledger, purchasing, production, payroll, staff,
        // reports and factory management stay blocked regardless of overrides.
        if (isSalesManagerRole(role) && module != AppModules.SALES) return false
        if (module == AppModules.STOCK && isStockForbiddenForRole(role)) return false
        if (isModuleBlocked(module)) return false
        return roleAllows || isModuleGranted(module)
    }

    /**
     * Warehouse Stock/Ledger visibility: owner/factory manager/store keeper by
     * default, or an explicit non-blocked stock module grant for another role.
     * Production Supervisors are always excluded.
     */
    val canUseStockModule: Boolean
        get() = !isStockForbiddenForRole(role) &&
            canAccessModule(AppModules.STOCK, canUseStockTools)

    /**
     * Transfers visibility: owner/store keeper by default, or an explicit
     * non-blocked stock module grant for another role. Production Supervisors
     * are always excluded.
     */
    val canUseTransfersModule: Boolean
        get() = !isStockForbiddenForRole(role) &&
            canAccessModule(AppModules.STOCK, canUseTransfers)

    var selectedFactoryId by mutableStateOf<String?>(null)
        private set
    var attendanceDate by mutableStateOf(today())
        private set
    var payrollMonth by mutableStateOf(currentMonth())
        private set

    // Serialises refreshes so a late response cannot clear a newer load's spinner
    // or overwrite state while another load is still running.
    private val loadMutex = Mutex()

    var isLoading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** True while a create/save RPC is in flight; submit buttons use this lock. */
    var isSaving by mutableStateOf(false)
        private set

    /**
     * Live available stock for an item in the selected factory. When
     * [factoryId] is null the sum across every visible factory is returned, so
     * "All Factories" pickers still show a useful balance.
     */
    fun availableStock(itemId: String, factoryId: String? = selectedFactoryId): Double {
        val scoped = if (factoryId == null) balances else balances.filter { it.factoryId == factoryId }
        return scoped.filter { it.itemId == itemId }.sumOf { it.quantity }
    }

    fun signIn(email: String, password: String, onComplete: (String?) -> Unit) {
        scope.launch {
            isLoading = true
            try {
                repository.signIn(email, password)
                role = repository.session.role
                isApproved = repository.session.isApproved
                isRemoved = repository.session.isRemoved
                allFactories = repository.session.allFactories
                this@BakeryAppState.email = repository.session.email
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

    /**
     * Re-check approval/removal flags without signing out. A user who was just
     * restored by the owner can tap "Check again" on the Access Removed screen.
     */
    fun refreshAccess(onComplete: (String?) -> Unit) {
        scope.launch {
            isLoading = true
            try {
                repository.refreshSessionProfile()
                role = repository.session.role
                isApproved = repository.session.isApproved
                isRemoved = repository.session.isRemoved
                allFactories = repository.session.allFactories
                this@BakeryAppState.email = repository.session.email
                displayName = repository.session.fullName
                if (isApproved && !isRemoved) {
                    selectedFactoryId = if (role == BakeryRole.OWNER) null else repository.session.factoryId
                    load()
                    onComplete(null)
                } else if (isRemoved) {
                    onComplete("Your access is still removed. Ask the owner to restore / re-approve your account.")
                } else {
                    onComplete("Your account is still waiting for owner approval.")
                }
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isLoading = false
            }
        }
    }

    /** Self-service staff registration; the new account waits for owner approval. */
    fun registerStaff(
        fullName: String,
        email: String,
        password: String,
        onComplete: (String?) -> Unit,
    ) {
        scope.launch {
            try {
                repository.signUp(fullName, email, password)
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to create the account. Please try again.")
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
            isApproved = false
            isRemoved = false
            allFactories = false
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
            suppliers = emptyList()
            purchaseOrders = emptyList()
            purchaseOrderItems = emptyList()
            goodsReceipts = emptyList()
            supplierPayments = emptyList()
            supplierBalances = emptyList()
            customers = emptyList()
            salesOrders = emptyList()
            salesOrderItems = emptyList()
            salesPayments = emptyList()
            deliveries = emptyList()
            customerBalances = emptyList()
            topDistributors = emptyList()
            recipes = emptyList()
            recipeIngredients = emptyList()
            productionBatches = emptyList()
            productionConsumptions = emptyList()
            productionOutputs = emptyList()
            productionWaste = emptyList()
            productionToSalesBalances = emptyList()
            productionToSalesIssues = emptyList()
            batchSummaries = emptyList()
            factorySnapshots = emptyList()
            companySnapshot = null
            lowStockAlerts = emptyList()
            auditLogs = emptyList()
            manageableProfiles = emptyList()
            modulePermissions = emptyList()
            penaltyRules = emptyList()
            penalties = emptyList()
            moduleRestrictions = emptyList()
            recordEditGrants = emptyList()
            myRecordEditPermissions = emptyMap()
            selectedFactoryId = null
            message = null
            isLoading = false
            onComplete()
        }
    }

    suspend fun load() = loadMutex.withLock {
        // Unapproved accounts have no operational access; they only see the pending screen.
        if (!repository.isSignedIn() || !isApproved || isRemoved) {
            isLoading = false
            return@withLock
        }
        isLoading = true
        try {
            factories = repository.listFactories()
            modulePermissions = repository.listModulePermissions()
            if (role != BakeryRole.OWNER && selectedFactoryId == null) {
                selectedFactoryId = repository.session.factoryId
            }
            if (isModuleAllowed(AppModules.PAYROLL)) {
                employees = repository.listEmployees(selectedFactoryId)
                attendance = repository.listAttendance(selectedFactoryId, attendanceDate)
                payrollRuns = repository.listPayrollRuns(selectedFactoryId, payrollMonth)
                payrollItems = repository.listPayrollItems(selectedFactoryId)
            }
            // Every operational role needs the item/warehouse catalogues and live
            // balances for the pickers in stock, purchasing, sales and production.
            // Explicit owner `allowed` overrides (022) surface a module the role
            // would not normally see, so load its data whenever it is accessible.
            val stockVisible = canUseStockModule
            val transfersVisible = canUseTransfersModule
            val purchasingVisible = canAccessModule(AppModules.PURCHASING, canUsePurchasing)
            val salesVisible = canAccessModule(AppModules.SALES, canUseSales)
            val productionVisible = canAccessModule(AppModules.PRODUCTION, canUseProduction)
            if (stockVisible || purchasingVisible || salesVisible || productionVisible ||
                canUseStockTools || canUsePurchasing || canUseSales || canUseProduction
            ) {
                items = repository.listItems()
                warehouses = repository.listWarehouses()
            }
            // Production Supervisors never read the store warehouse balance.
            val loadWarehouseBalances = !isStockForbiddenForRole(role) &&
                (stockVisible || purchasingVisible || salesVisible || productionVisible)
            if (loadWarehouseBalances) {
                balances = repository.listInventoryBalances(selectedFactoryId)
            } else {
                balances = emptyList()
            }
            if (stockVisible) {
                ledger = repository.listStockLedger(selectedFactoryId)
            } else {
                ledger = emptyList()
            }
            if (transfersVisible) {
                transfers = repository.listTransfers()
            } else {
                transfers = emptyList()
            }
            if (purchasingVisible) {
                suppliers = repository.listSuppliers(selectedFactoryId)
                purchaseOrders = repository.listPurchaseOrders(selectedFactoryId)
                purchaseOrderItems = repository.listPurchaseOrderItems(selectedFactoryId)
                goodsReceipts = repository.listGoodsReceipts(selectedFactoryId)
                supplierPayments = repository.listSupplierPayments(selectedFactoryId)
                supplierBalances = repository.listSupplierBalances(selectedFactoryId)
            }
            if (salesVisible) {
                customers = repository.listCustomers(selectedFactoryId)
                salesOrders = repository.listSalesOrders(selectedFactoryId)
                salesOrderItems = repository.listSalesOrderItems(selectedFactoryId)
                salesPayments = repository.listSalesPayments(selectedFactoryId)
                deliveries = repository.listDeliveries(selectedFactoryId)
                customerBalances = repository.listCustomerBalances(selectedFactoryId)
                topDistributors = repository.listTopDistributors(selectedFactoryId)
            }
            if (productionVisible) {
                recipes = repository.listRecipes(selectedFactoryId)
                recipeIngredients = repository.listRecipeIngredients(selectedFactoryId)
                productionBatches = repository.listProductionBatches(selectedFactoryId)
                productionConsumptions = repository.listProductionConsumptions(selectedFactoryId)
                productionOutputs = repository.listProductionOutputs(selectedFactoryId)
                productionWaste = repository.listProductionWaste(selectedFactoryId)
                batchSummaries = repository.listBatchSummaries(selectedFactoryId)
                productionMaterialBalances =
                    repository.listProductionMaterialBalances(selectedFactoryId)
                productionMaterialIssues =
                    repository.listProductionMaterialIssues(selectedFactoryId)
            }
            // Production -> sales handoff data for the production supervisor,
            // the Sales Manager and the owner.
            if (canViewProductionToSales) {
                productionToSalesBalances =
                    repository.listProductionToSalesBalances(selectedFactoryId)
                productionToSalesIssues =
                    repository.listProductionToSalesIssues(selectedFactoryId)
            } else {
                productionToSalesBalances = emptyList()
                productionToSalesIssues = emptyList()
            }
            // Reporting is scoped by RLS and hidden entirely when the reports module is blocked.
            if (isModuleAllowed(AppModules.REPORTS)) {
                factorySnapshots = repository.listFactorySnapshots(selectedFactoryId)
                lowStockAlerts = repository.listLowStockAlerts(selectedFactoryId)
                if (isOwner) {
                    companySnapshot = repository.companySnapshot()
                    auditLogs = repository.listRecentAuditLogs(selectedFactoryId)
                }
            }
            if (isOwner) {
                manageableProfiles = repository.listManageableProfiles()
                penaltyRules = repository.listPenaltyRules()
                penalties = repository.listPenalties()
                moduleRestrictions = repository.listModuleRestrictions()
                recordEditGrants = repository.listRecordEditGrants(null)
            }
            myRecordEditPermissions = repository.myRecordEditPermissions(selectedFactoryId)
            message = null
        } catch (e: BakeryException) {
            message = e.message
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message?.takeIf { it.isNotBlank() }
                ?: "Unable to load bakery data. Please try again."
        } finally {
            isLoading = false
        }
    }

    /**
     * Lightweight refresh of the store -> production queue so a supervisor who
     * opens Raw Materials sees newly dispatched pending issues without a full
     * reload of every screen's data.
     */
    suspend fun refreshProductionMaterials() {
        if (!repository.isSignedIn() || !isApproved || isRemoved) return
        try {
            productionMaterialBalances = repository.listProductionMaterialBalances(selectedFactoryId)
            productionMaterialIssues = repository.listProductionMaterialIssues(selectedFactoryId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the last known list if the background refresh fails.
        }
    }

    /**
     * Lightweight refresh of the production -> sales handoff so opening the
     * Sales Handoff / Production Output / Receipts tabs shows newly sent
     * receipts and approved balances without reloading every screen.
     */
    suspend fun refreshProductionToSales() {
        if (!repository.isSignedIn() || !isApproved || isRemoved) return
        if (!canViewProductionToSales) return
        try {
            productionToSalesBalances = repository.listProductionToSalesBalances(selectedFactoryId)
            productionToSalesIssues = repository.listProductionToSalesIssues(selectedFactoryId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the last known list if the background refresh fails.
        }
    }

    fun selectFactory(factoryId: String?) {
        selectedFactoryId = factoryId
        scope.launch { load() }
    }

    fun updateAttendanceDate(value: String) {
        attendanceDate = value
        scope.launch { load() }
    }

    fun updatePayrollMonth(value: String) {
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

    fun createPayrollRun(
        factoryId: String,
        periodMonth: String,
        employees: List<Employee>,
        onComplete: (String?) -> Unit,
    ) {
        scope.launch {
            try {
                repository.createPayrollRun(factoryId, periodMonth, employees)
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            }
        }
    }

    fun createCustomer(
        factoryId: String,
        code: String,
        name: String,
        customerType: String,
        isDistributor: Boolean,
        creditLimit: Double,
        contactPerson: String?,
        phone: String?,
        email: String?,
        address: String?,
        onComplete: (String?, String?) -> Unit,
    ) {
        scope.launch {
            try {
                val customer = repository.createCustomer(
                    factoryId = factoryId,
                    code = code,
                    name = name,
                    customerType = customerType,
                    isDistributor = isDistributor,
                    creditLimit = creditLimit,
                    contactPerson = contactPerson,
                    phone = phone,
                    email = email,
                    address = address,
                )
                load()
                onComplete(null, customer.id)
            } catch (e: BakeryException) {
                onComplete(e.message, null)
            }
        }
    }

    fun createSupplier(
        factoryId: String,
        code: String,
        name: String,
        contactPerson: String?,
        phone: String?,
        email: String?,
        address: String?,
        paymentTermsDays: Int,
        onComplete: (String?, String?) -> Unit,
    ) {
        scope.launch {
            try {
                val supplier = repository.createSupplier(
                    factoryId = factoryId,
                    code = code,
                    name = name,
                    contactPerson = contactPerson,
                    phone = phone,
                    email = email,
                    address = address,
                    paymentTermsDays = paymentTermsDays,
                )
                load()
                onComplete(null, supplier.id)
            } catch (e: BakeryException) {
                onComplete(e.message, null)
            }
        }
    }

    fun postStockMovement(
        factoryId: String,
        warehouseId: String,
        itemId: String,
        movementType: String,
        quantityChange: Double,
        unitCost: Double,
        notes: String?,
        clientRequestId: String? = null,
        onComplete: (String?) -> Unit,
    ) {
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                repository.postStockMovement(
                    factoryId, warehouseId, itemId, movementType, quantityChange, unitCost, notes,
                    clientRequestId,
                )
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                if (e.isTimeout) {
                    // The server may have committed the movement after the client gave up.
                    // Refresh the ledger/balances so the user can check the latest movements;
                    // retrying with the same client_request_id is idempotent server-side.
                    scope.launch { runCatching { load() } }
                    onComplete(
                        "The server took too long to respond. Latest movements are being refreshed — " +
                            "check the ledger before retrying. Retrying this form will not duplicate the movement.",
                    )
                } else {
                    onComplete(e.message)
                }
            } finally {
                isSaving = false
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
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                repository.createTransfer(
                    itemId, quantity, sourceWarehouseId, destinationWarehouseId, notes,
                )
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isSaving = false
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
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isSaving = false
            }
        }
    }

    fun createPurchaseOrder(
        supplierId: String,
        orderDate: String,
        expectedDate: String?,
        notes: String?,
        items: List<PoItemInput>,
        onComplete: (String?) -> Unit,
    ) = purchasingAction(onComplete) {
        repository.createPurchaseOrder(supplierId, orderDate, expectedDate, notes, items)
    }

    fun approvePurchaseOrder(purchaseOrderId: String, onComplete: (String?) -> Unit) =
        purchasingAction(onComplete) { repository.approvePurchaseOrder(purchaseOrderId) }

    fun cancelPurchaseOrder(purchaseOrderId: String, onComplete: (String?) -> Unit) =
        purchasingAction(onComplete) { repository.cancelPurchaseOrder(purchaseOrderId) }

    fun receiveGoods(
        purchaseOrderId: String,
        warehouseId: String,
        receiptDate: String,
        lines: List<ReceiptLineInput>,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = purchasingAction(onComplete) {
        repository.receiveGoods(purchaseOrderId, warehouseId, receiptDate, lines, notes)
    }

    fun recordSupplierPayment(
        supplierId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String?,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) {
        val balance = supplierBalances.firstOrNull { it.supplierId == supplierId }
        val remaining = balance?.let { remainingPaymentBalance(it.totalValue, it.paidTotal) } ?: 0.0
        paymentOverpaymentError(amount, remaining)?.let { message ->
            onComplete(message)
            return
        }
        purchasingAction(onComplete) {
            repository.recordSupplierPayment(supplierId, paymentDate, amount, method, reference, notes)
        }
    }

    private fun purchasingAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isSaving = false
            }
        }
    }

    fun createSalesOrder(
        customerId: String,
        orderDate: String,
        notes: String?,
        items: List<SalesOrderItemInput>,
        factoryId: String? = selectedFactoryId,
        onComplete: (String?) -> Unit,
    ) = salesAction(onComplete) {
        repository.createSalesOrder(customerId, orderDate, notes, items, factoryId)
    }

    fun confirmSalesOrder(salesOrderId: String, onComplete: (String?) -> Unit) =
        salesAction(onComplete) { repository.confirmSalesOrder(salesOrderId) }

    fun cancelSalesOrder(salesOrderId: String, onComplete: (String?) -> Unit) =
        salesAction(onComplete) { repository.cancelSalesOrder(salesOrderId) }

    fun createDelivery(
        salesOrderId: String,
        warehouseId: String,
        deliveryDate: String,
        lines: List<DeliveryLineInput>,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = salesAction(onComplete) {
        repository.createDelivery(salesOrderId, warehouseId, deliveryDate, lines, notes)
    }

    fun dispatchDelivery(deliveryId: String, driverName: String, onComplete: (String?) -> Unit) =
        salesAction(onComplete) { repository.dispatchDelivery(deliveryId, driverName) }

    fun completeDelivery(deliveryId: String, onComplete: (String?) -> Unit) =
        salesAction(onComplete) { repository.completeDelivery(deliveryId) }

    fun cancelDelivery(deliveryId: String, onComplete: (String?) -> Unit) =
        salesAction(onComplete) { repository.cancelDelivery(deliveryId) }

    fun recordSalesPayment(
        customerId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String?,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) {
        val balance = customerBalances.firstOrNull { it.customerId == customerId }
        val remaining = balance?.let { remainingPaymentBalance(it.deliveredTotal, it.paidTotal) } ?: 0.0
        paymentOverpaymentError(amount, remaining)?.let { message ->
            onComplete(message)
            return
        }
        salesAction(onComplete) {
            repository.recordSalesPayment(customerId, paymentDate, amount, method, reference, notes)
        }
    }

    private fun salesAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isSaving = false
            }
        }
    }

    fun createRecipe(
        factoryId: String,
        code: String,
        name: String,
        description: String?,
        outputItemId: String,
        outputQuantity: Double,
        ingredients: List<RecipeIngredientInput>,
        onComplete: (String?) -> Unit,
    ) = productionAction(onComplete) {
        repository.createRecipe(
            factoryId, code, name, description, outputItemId, outputQuantity, ingredients,
        )
    }

    fun setRecipeActive(recipeId: String, isActive: Boolean, onComplete: (String?) -> Unit) =
        productionAction(onComplete) { repository.setRecipeActive(recipeId, isActive) }

    fun createProductionBatch(
        recipeId: String,
        inputWarehouseId: String,
        outputWarehouseId: String,
        plannedDate: String,
        multiplier: Double,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = productionAction(onComplete) {
        repository.createProductionBatch(
            recipeId, inputWarehouseId, outputWarehouseId, plannedDate, multiplier, notes,
        )
    }

    fun startProductionBatch(batchId: String, onComplete: (String?) -> Unit) =
        productionAction(onComplete) { repository.startProductionBatch(batchId) }

    fun completeProductionBatch(
        batchId: String,
        producedQuantity: Double,
        wasteLines: List<WasteLineInput>,
        onComplete: (String?) -> Unit,
    ) = productionAction(onComplete) {
        repository.completeProductionBatch(batchId, producedQuantity, wasteLines)
    }

    fun cancelProductionBatch(batchId: String, onComplete: (String?) -> Unit) =
        productionAction(onComplete) { repository.cancelProductionBatch(batchId) }

    fun issueRawMaterialToProduction(
        factoryId: String,
        warehouseId: String,
        itemId: String,
        quantity: Double,
        issueDate: String,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = productionAction(onComplete) {
        repository.issueRawMaterialToProduction(
            factoryId, warehouseId, itemId, quantity, issueDate, notes,
        )
    }

    fun approveProductionMaterialIssue(issueId: String, onComplete: (String?) -> Unit) =
        productionAction(onComplete) { repository.approveRawMaterialIssue(issueId) }

    fun rejectProductionMaterialIssue(
        issueId: String,
        reason: String?,
        onComplete: (String?) -> Unit,
    ) = productionAction(onComplete) {
        repository.rejectRawMaterialIssue(issueId, reason)
    }

    fun issueProductionOutputToSales(
        factoryId: String,
        itemId: String,
        quantity: Double,
        issueDate: String,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = productionAction(onComplete) {
        repository.issueProductionOutputToSales(factoryId, itemId, quantity, issueDate, notes)
    }

    fun approveProductionToSalesIssue(issueId: String, onComplete: (String?) -> Unit) =
        productionAction(onComplete) { repository.approveProductionToSalesIssue(issueId) }

    private fun productionAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } finally {
                isSaving = false
            }
        }
    }

    fun approveUserAccount(
        userId: String,
        role: BakeryRole,
        factoryId: String?,
        fullName: String?,
        onComplete: (String?) -> Unit,
    ) = userAdminAction(onComplete) {
        repository.approveUserAccount(userId, role, factoryId, fullName)
    }

    /**
     * Owner provisioning: create the auth account, then immediately approve it
     * with the chosen role/factory. If approval fails the account stays pending,
     * so it can still be handled from the approval list.
     */
    fun inviteStaff(
        fullName: String,
        email: String,
        password: String,
        role: BakeryRole,
        factoryId: String?,
        onComplete: (String?) -> Unit,
    ) = userAdminAction(onComplete) {
        val userId = repository.signUp(fullName, email, password)
        repository.approveUserAccount(userId, role, factoryId, fullName.trim())
    }

    fun setUserAccountActive(
        userId: String,
        isActive: Boolean,
        onComplete: (String?) -> Unit,
    ) = userAdminAction(onComplete) {
        repository.setUserAccountActive(userId, isActive)
    }

    /** Owner-only password reset via the set_user_password RPC (bcrypt in auth.users). */
    fun setUserPassword(
        userId: String,
        password: String,
        onComplete: (String?) -> Unit,
    ) = userAdminAction(onComplete) {
        repository.setUserPassword(userId, password)
    }

    private fun userAdminAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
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

    fun createPenaltyRule(
        factoryId: String?,
        role: BakeryRole,
        module: String,
        deadlineHours: Double,
        deductionAmount: Double,
        isActive: Boolean,
        onComplete: (String?) -> Unit,
    ) = complianceAction(onComplete) {
        repository.createPenaltyRule(factoryId, role, module, deadlineHours, deductionAmount, isActive)
    }

    fun updatePenaltyRule(
        ruleId: String,
        deadlineHours: Double,
        deductionAmount: Double,
        isActive: Boolean,
        onComplete: (String?) -> Unit,
    ) = complianceAction(onComplete) {
        repository.updatePenaltyRule(ruleId, deadlineHours, deductionAmount, isActive)
    }

    fun evaluatePenalty(
        employeeId: String,
        role: BakeryRole,
        module: String,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = complianceAction(onComplete) {
        repository.evaluatePenalty(employeeId, role, module, notes)
    }

    fun adjustPenaltyDeduction(penaltyId: String, amount: Double, onComplete: (String?) -> Unit) =
        complianceAction(onComplete) { repository.adjustPenaltyDeduction(penaltyId, amount) }

    fun applyPenaltyToPayroll(penaltyId: String, payrollRunId: String, onComplete: (String?) -> Unit) =
        complianceAction(onComplete) { repository.applyPenaltyToPayroll(penaltyId, payrollRunId) }

    fun waivePenalty(penaltyId: String, reason: String?, onComplete: (String?) -> Unit) =
        complianceAction(onComplete) { repository.waivePenalty(penaltyId, reason) }

    fun setModuleRestriction(
        userId: String,
        module: String,
        isBlocked: Boolean,
        reason: String?,
        onComplete: (String?) -> Unit,
    ) = complianceAction(onComplete) {
        repository.setModuleRestriction(userId, module, isBlocked, reason)
    }

    fun removeUserFromApp(userId: String, reason: String?, onComplete: (String?) -> Unit) =
        complianceAction(onComplete) { repository.removeUserFromApp(userId, reason) }

    fun grantEditPermission(
        factoryId: String?,
        role: BakeryRole?,
        userId: String?,
        recordType: String,
        allowOnce: Boolean,
        expiresAt: String?,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = ownerAction(onComplete) {
        repository.grantRecordEditPermission(
            factoryId = factoryId,
            role = role,
            userId = userId,
            recordType = recordType,
            allowOnce = allowOnce,
            expiresAt = expiresAt,
            notes = notes,
        )
    }

    fun revokeEditPermission(grantId: String, onComplete: (String?) -> Unit) =
        ownerAction(onComplete) { repository.revokeRecordEditPermission(grantId) }

    fun resetItemStock(
        factoryId: String,
        warehouseId: String,
        itemIds: List<String>,
        reason: String?,
        onComplete: (String?) -> Unit,
    ) = ownerAction(onComplete) {
        repository.resetItemStock(factoryId, warehouseId, itemIds, reason)
    }

    fun ownerUpdateSalesPayment(
        paymentId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String?,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) {
        val payment = salesPayments.firstOrNull { it.id == paymentId }
        val balance = payment?.let { row ->
            customerBalances.firstOrNull { it.customerId == row.customerId }
        }
        if (payment != null && balance != null) {
            val remaining = balance.deliveredTotal - balance.paidTotal + payment.amount
            paymentOverpaymentError(amount, remaining)?.let { message ->
                onComplete(message)
                return
            }
        }
        ownerAction(onComplete) {
            repository.ownerUpdateSalesPayment(paymentId, paymentDate, amount, method, reference, notes)
        }
    }

    fun ownerUpdateSupplierPayment(
        paymentId: String,
        paymentDate: String,
        amount: Double,
        method: String,
        reference: String?,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) {
        val payment = supplierPayments.firstOrNull { it.id == paymentId }
        val balance = payment?.let { row ->
            supplierBalances.firstOrNull { it.supplierId == row.supplierId }
        }
        if (payment != null && balance != null) {
            val remaining = balance.totalValue - balance.paidTotal + payment.amount
            paymentOverpaymentError(amount, remaining)?.let { message ->
                onComplete(message)
                return
            }
        }
        ownerAction(onComplete) {
            repository.ownerUpdateSupplierPayment(paymentId, paymentDate, amount, method, reference, notes)
        }
    }

    fun ownerUpdateSalesOrder(
        salesOrderId: String,
        orderDate: String,
        notes: String?,
        onComplete: (String?) -> Unit,
    ) = ownerAction(onComplete) {
        repository.ownerUpdateSalesOrder(salesOrderId, orderDate, notes)
    }

    fun ownerUpdatePurchaseOrder(
        purchaseOrderId: String,
        orderDate: String,
        expectedDate: String?,
        notes: String?,
        lines: List<com.whitelight.bakery.shared.PurchaseOrderLineCorrectionInput> = emptyList(),
        onComplete: (String?) -> Unit,
    ) = ownerAction(onComplete) {
        repository.ownerUpdatePurchaseOrder(purchaseOrderId, orderDate, expectedDate, notes, lines)
    }

    // -----------------------------------------------------------------------
    // Grant-based edits: owner or an active temporary edit permission.
    // A successful one-time edit consumes the grant and reload() refreshes it.
    // -----------------------------------------------------------------------
    fun updateSupplier(
        supplierId: String,
        factoryId: String,
        code: String,
        name: String?,
        contactPerson: String?,
        phone: String?,
        email: String?,
        address: String?,
        paymentTermsDays: Int,
        isActive: Boolean,
        onComplete: (String?) -> Unit,
    ) = editAction(onComplete) {
        repository.updateSupplier(
            supplierId, factoryId, code, name, contactPerson, phone, email, address,
            paymentTermsDays, isActive,
        )
    }

    fun updateCustomer(
        customerId: String,
        factoryId: String,
        code: String,
        name: String,
        customerType: String,
        isDistributor: Boolean,
        creditLimit: Double,
        contactPerson: String?,
        phone: String?,
        email: String?,
        address: String?,
        onComplete: (String?) -> Unit,
    ) = editAction(onComplete) {
        repository.updateCustomer(
            customerId, factoryId, code, name, customerType, isDistributor, creditLimit,
            contactPerson, phone, email, address,
        )
    }

    fun updateRecipe(
        recipeId: String,
        description: String?,
        outputItemId: String,
        outputQuantity: Double,
        ingredients: List<com.whitelight.bakery.shared.RecipeIngredientInput>,
        onComplete: (String?) -> Unit,
    ) = editAction(onComplete) {
        repository.updateRecipe(recipeId, description, outputItemId, outputQuantity, ingredients)
    }

    fun updatePurchaseOrderDetails(
        purchaseOrderId: String,
        orderDate: String,
        expectedDate: String? = null,
        notes: String? = null,
        quantity: Double? = null,
        unitCost: Double? = null,
        onComplete: (String?) -> Unit,
    ) = editAction(onComplete) {
        repository.updatePurchaseOrderDetails(
            purchaseOrderId = purchaseOrderId,
            orderDate = orderDate,
            expectedDate = expectedDate,
            notes = notes,
        )
    }

    /**
     * Owner or purchasing-grant holder can correct a purchase-order line's
     * whole physical quantity and unit price. The SQL RPC reconciles receipts,
     * supplier-derived totals, stock balances, unit cost and the ledger.
     */
    fun updatePurchaseOrderLine(
        purchaseOrderItemId: String,
        quantityOrdered: Double,
        unitCost: Double,
        reason: String? = null,
        onComplete: (String?) -> Unit,
    ) = editAction(onComplete) {
        repository.updatePurchaseOrderLine(
            purchaseOrderItemId = purchaseOrderItemId,
            quantityOrdered = quantityOrdered,
            unitCost = unitCost,
            reason = reason,
        )
    }

    fun updateGoodsReceiptDetails(
        goodsReceiptId: String,
        receiptDate: String,
        quantity: Double? = null,
        unitCost: Double? = null,
        notes: String? = null,
        onComplete: (String?) -> Unit,
    ) = editAction(onComplete) {
        repository.updateGoodsReceiptDetails(
            goodsReceiptId = goodsReceiptId,
            receiptDate = receiptDate,
            quantity = quantity,
            unitCost = unitCost,
            notes = notes,
        )
    }

    private fun editAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to save this edit. Please try again.")
            } finally {
                isSaving = false
            }
        }
    }

    private fun ownerAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        if (!isOwner) {
            onComplete("Only the owner can use these controls.")
            return
        }
        if (isSaving) {
            onComplete("Please wait for the current save to finish.")
            return
        }
        isSaving = true
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to complete this owner action. Please try again.")
            } finally {
                isSaving = false
            }
        }
    }

    private fun complianceAction(onComplete: (String?) -> Unit, action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to complete this action. Please try again.")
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
