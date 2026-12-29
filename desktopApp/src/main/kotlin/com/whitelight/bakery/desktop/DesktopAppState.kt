package com.whitelight.bakery.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CancellationException
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.canUseProduction as roleCanUseProduction
import com.whitelight.bakery.shared.canUseStockTools as roleCanUseStockTools
import com.whitelight.bakery.shared.canUseTransfers as roleCanUseTransfers
import com.whitelight.bakery.shared.canUseWorkforceTools as roleCanUseWorkforceTools
import com.whitelight.bakery.shared.isStockForbiddenForRole
import com.whitelight.bakery.shared.paymentOverpaymentError
import com.whitelight.bakery.shared.remainingPaymentBalance
import com.whitelight.bakery.shared.AttendanceRecord
import com.whitelight.bakery.shared.AuditLogEntry
import com.whitelight.bakery.shared.CompliancePenalty
import com.whitelight.bakery.shared.BakeryException
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.BatchSummary
import com.whitelight.bakery.shared.Customer
import com.whitelight.bakery.shared.CustomerBalance
import com.whitelight.bakery.shared.CompanySnapshot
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
import com.whitelight.bakery.shared.ProductionOutput
import com.whitelight.bakery.shared.ProductionWaste
import com.whitelight.bakery.shared.PayrollItem
import com.whitelight.bakery.shared.PayrollRun
import com.whitelight.bakery.shared.PoItemInput
import com.whitelight.bakery.shared.PurchaseOrder
import com.whitelight.bakery.shared.PurchaseOrderItem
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
import com.whitelight.bakery.shared.SupplierBalance
import com.whitelight.bakery.shared.SupplierPayment
import com.whitelight.bakery.shared.TopDistributor
import com.whitelight.bakery.shared.UserProfileInfo
import com.whitelight.bakery.shared.WarehouseInfo
import com.whitelight.bakery.shared.WasteLineInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class OwnerWorkspaceData(
    val companyEmployees: List<Employee>,
    val companyRuns: List<PayrollRun>,
    val companyItems: List<PayrollItem>,
    val factorySnapshots: List<FactorySnapshot>,
    val lowStockAlerts: List<LowStockAlert>,
    val companySnapshot: CompanySnapshot?,
    val auditLogs: List<AuditLogEntry>,
    val manageableProfiles: List<UserProfileInfo>,
    val penaltyRules: List<PenaltyRule>,
    val penalties: List<CompliancePenalty>,
    val moduleRestrictions: List<ModuleRestriction>,
    val recordEditGrants: List<RecordEditGrant>,
)

private data class PurchasingWorkspaceData(
    val suppliers: List<Supplier>,
    val purchaseOrders: List<PurchaseOrder>,
    val purchaseOrderItems: List<PurchaseOrderItem>,
    val goodsReceipts: List<GoodsReceipt>,
    val supplierPayments: List<SupplierPayment>,
    val supplierBalances: List<SupplierBalance>,
)

private data class SalesWorkspaceData(
    val customers: List<Customer>,
    val salesOrders: List<SalesOrder>,
    val salesOrderItems: List<SalesOrderItem>,
    val salesPayments: List<SalesPayment>,
    val deliveries: List<Delivery>,
    val customerBalances: List<CustomerBalance>,
    val topDistributors: List<TopDistributor>,
)

private data class ProductionWorkspaceData(
    val recipes: List<Recipe>,
    val recipeIngredients: List<RecipeIngredient>,
    val productionBatches: List<ProductionBatch>,
    val productionConsumptions: List<ProductionConsumption>,
    val productionOutputs: List<ProductionOutput>,
    val productionWaste: List<ProductionWaste>,
    val batchSummaries: List<BatchSummary>,
    val productionMaterialBalances: List<ProductionMaterialBalance>,
    val productionMaterialIssues: List<ProductionMaterialIssue>,
)

private data class WorkspaceSnapshot(
    val factories: List<FactoryInfo>,
    val modulePermissions: List<ModulePermission>,
    val employees: List<Employee>,
    val attendance: List<AttendanceRecord>,
    val payrollRuns: List<PayrollRun>,
    val payrollItems: List<PayrollItem>,
    val owner: OwnerWorkspaceData?,
    val items: List<Item>,
    val warehouses: List<WarehouseInfo>,
    val balances: List<InventoryBalance>,
    val ledger: List<StockLedgerEntry>,
    val transfers: List<InterFactoryTransfer>,
    val purchasing: PurchasingWorkspaceData?,
    val sales: SalesWorkspaceData?,
    val production: ProductionWorkspaceData?,
    val myRecordEditPermissions: Map<String, RecordEditPermission>,
)

/** Owner desktop state. All reads are scoped by RLS to the signed-in owner's visibility. */
class DesktopAppState(private val scope: CoroutineScope) {
    private val repository = DesktopAppContainer.repository

    val hasConfig: Boolean get() = DesktopAppContainer.hasConfig

    var isSignedIn by mutableStateOf(false)
        private set
    var isApproved by mutableStateOf(false)
        private set
    var isRemoved by mutableStateOf(false)
        private set
    var role by mutableStateOf<BakeryRole?>(null)
        private set
    var email by mutableStateOf<String?>(null)
        private set
    var displayName by mutableStateOf<String?>(null)
        private set

    val isOwner: Boolean get() = role == BakeryRole.OWNER
    // The desktop gate admits only the owner, so all purchasing actions are available.
    val canUsePurchasing: Boolean get() = isOwner
    val canCreatePurchaseOrders: Boolean get() = isOwner
    val canApprovePurchaseOrders: Boolean get() = isOwner
    val canRecordSupplierPayments: Boolean get() = isOwner
    // Owner-only desktop: every sales action is available.
    val canUseSales: Boolean get() = isOwner
    val canCreateCustomers: Boolean get() = isOwner
    val canCreateSalesOrders: Boolean get() = isOwner
    val canConfirmSalesOrders: Boolean get() = isOwner
    val canRecordSalesPayments: Boolean get() = isOwner
    val canCreatePayrollRun: Boolean get() = isOwner
    val canUseWorkforceTools: Boolean get() = roleCanUseWorkforceTools(role)
    // Owner-only desktop: full stock and production control across every factory.
    val canUseStockTools: Boolean get() = roleCanUseStockTools(role)
    /** Transfers are strictly for the owner and store keeper unless the stock module is explicitly granted. */
    val canUseTransfers: Boolean get() = roleCanUseTransfers(role)
    val canUseProduction: Boolean get() = roleCanUseProduction(role)
    val canManageProduction: Boolean get() = isOwner
    /** The desktop app is owner-only, so the owner may issue and approve. */
    val canIssueProductionMaterials: Boolean get() = isOwner
    val canApproveProductionMaterials: Boolean get() = isOwner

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

    // Company-wide values power the owner summary cards even when a site is selected.
    var companyEmployees by mutableStateOf<List<Employee>>(emptyList())
        private set
    var companyRuns by mutableStateOf<List<PayrollRun>>(emptyList())
        private set
    var companyItems by mutableStateOf<List<PayrollItem>>(emptyList())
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

    /** Owner or an active unexpired temporary grant for this record type. */
    fun canEditRecord(recordType: String): Boolean {
        if (isOwner) return true
        val permission = myRecordEditPermissions[recordType] ?: return false
        if (!permission.allowed) return false
        val expiresAt = permission.expiresAtMs ?: return true
        return permissionClockMillis < expiresAt
    }

    var permissionClockMillis by mutableStateOf(System.currentTimeMillis())
        private set

    init {
        scope.launch {
            var tick = 0
            while (true) {
                // Second-level clock hides expired grants immediately; a
                // five-second refresh picks up owner revocation promptly.
                delay(1_000)
                permissionClockMillis = System.currentTimeMillis()
                tick += 1
                if (tick % 5 == 0 && isSignedIn && isApproved && !isRemoved) {
                    val factorySnapshot = selectedFactoryId
                    val generation = sessionGeneration
                    try {
                        val (refreshed, refreshedModules) = withContext(Dispatchers.IO) {
                            repository.myRecordEditPermissions(factorySnapshot) to
                                repository.listModulePermissions()
                        }
                        if (generation == sessionGeneration && isSignedIn && isApproved && !isRemoved) {
                            commitState {
                                myRecordEditPermissions = refreshed
                                modulePermissions = refreshedModules
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Keep the last known permissions if the background refresh fails.
                    }
                }
            }
        }
    }

    fun isModuleAllowed(module: String): Boolean {
        if (isOwner) return true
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

    /** Blocked always wins; otherwise role default or explicit `allowed` override. */
    fun canAccessModule(module: String, roleAllows: Boolean): Boolean {
        if (isOwner) return true
        if (module == AppModules.STOCK && isStockForbiddenForRole(role)) return false
        if (isModuleBlocked(module)) return false
        return roleAllows || isModuleGranted(module)
    }

    /** Warehouse Stock/Ledger visibility; Production Supervisors are always excluded. */
    val canUseStockModule: Boolean
        get() = !isStockForbiddenForRole(role) &&
            canAccessModule(AppModules.STOCK, canUseStockTools)

    /** Transfers visibility; Production Supervisors are always excluded. */
    val canUseTransfersModule: Boolean
        get() = !isStockForbiddenForRole(role) &&
            canAccessModule(AppModules.STOCK, canUseTransfers)

    /**
     * Sidebar/dashboard destination visibility. Production Supervisors only
     * get Overview, Production, Reports and Factories when multi-factory;
     * Transfers/Stock/Ledger are always hidden regardless of module overrides.
     */
    fun canAccessDestination(title: String): Boolean = when (title) {
        "Overview", "Home" -> true
        "Factories" -> role != BakeryRole.PRODUCTION_SUPERVISOR || factories.size > 1
        "Staff", "Attendance", "Payroll" ->
            canAccessModule(AppModules.PAYROLL, canUseWorkforceTools)
        "Stock", "Ledger" ->
            !isStockForbiddenForRole(role) && canUseStockModule
        "Transfers" ->
            !isStockForbiddenForRole(role) && canUseTransfersModule
        "Purchasing" -> canAccessModule(AppModules.PURCHASING, canUsePurchasing)
        "Production" -> canAccessModule(AppModules.PRODUCTION, canUseProduction)
        "Sales" -> canAccessModule(AppModules.SALES, canUseSales)
        "Reports" -> canAccessModule(AppModules.REPORTS, true)
        "Users", "Compliance", "Owner Controls" -> isOwner
        else -> false
    }

    var selectedFactoryId by mutableStateOf<String?>(null)
        private set
    var attendanceDate by mutableStateOf(today())
        private set
    var payrollMonth by mutableStateOf(desktopTodayIsoMonth())
        private set
    // Serialised refreshes keep the spinner truthful and avoid stale overwrites.
    private val loadMutex = Mutex()
    // Incremented whenever the signed-in session is replaced or cleared so an
    // in-flight load cannot publish stale data across sign-in/sign-out.
    private var sessionGeneration = 0L

    var isLoading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** True while a create/save RPC is in flight; submit buttons use this lock. */
    var isSaving by mutableStateOf(false)
        private set

    /**
     * Live available stock for an item in the selected factory. When
     * [factoryId] is null the sum across every visible factory is returned.
     */
    fun availableStock(itemId: String, factoryId: String? = selectedFactoryId): Double {
        val scoped = if (factoryId == null) balances else balances.filter { it.factoryId == factoryId }
        return scoped.filter { it.itemId == itemId }.sumOf { it.quantity }
    }

    private fun commitState(block: () -> Unit) {
        Snapshot.withMutableSnapshot(block)
        Snapshot.sendApplyNotifications()
    }

    fun signIn(email: String, password: String, onComplete: (String?) -> Unit) {
        scope.launch {
            isLoading = true
            try {
                withContext(Dispatchers.IO) { repository.signIn(email, password) }
                val session = repository.session
                val signedInRole = session.role
                val signedInFactoryId = if (signedInRole == BakeryRole.OWNER) null else session.factoryId
                sessionGeneration += 1
                commitState {
                    role = signedInRole
                    isApproved = session.isApproved
                    isRemoved = session.isRemoved
                    this@DesktopAppState.email = session.email
                    displayName = session.fullName
                    selectedFactoryId = signedInFactoryId
                    isSignedIn = true
                }
                if (signedInRole == BakeryRole.OWNER) load()
                onComplete(null)
            } catch (e: BakeryException) {
                role = repository.session.role
                onComplete(e.message)
            } finally {
                isLoading = false
            }
        }
    }

    /** Re-check approval/removal flags without signing out (Access Removed screen). */
    fun refreshAccess(onComplete: (String?) -> Unit) {
        scope.launch {
            isLoading = true
            try {
                withContext(Dispatchers.IO) { repository.refreshSessionProfile() }
                val session = repository.session
                val refreshedRole = session.role
                val approved = session.isApproved
                val removed = session.isRemoved
                sessionGeneration += 1
                commitState {
                    role = refreshedRole
                    isApproved = approved
                    isRemoved = removed
                    this@DesktopAppState.email = session.email
                    displayName = session.fullName
                    if (approved && !removed) {
                        selectedFactoryId = if (refreshedRole == BakeryRole.OWNER) null else session.factoryId
                    }
                }
                if (approved && !removed) {
                    if (refreshedRole == BakeryRole.OWNER) load()
                    onComplete(null)
                } else if (removed) {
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

    private suspend fun fetchWorkspace(
        roleSnapshot: BakeryRole?,
        ownerSnapshot: Boolean,
        factoryId: String?,
        attendanceDateSnapshot: String,
    ): WorkspaceSnapshot {
        val factories = repository.listFactories()
        val modulePermissions = repository.listModulePermissions()
        val employees = repository.listEmployees(factoryId)
        val attendance = repository.listAttendance(factoryId, attendanceDateSnapshot)
        val payrollRuns = repository.listPayrollRuns(factoryId)
        val payrollItems = repository.listPayrollItems(factoryId)
        val companyEmployees = if (ownerSnapshot) repository.listEmployees(null) else emptyList()
        val companyRuns = if (ownerSnapshot) repository.listPayrollRuns(null) else emptyList()
        val companyItems = if (ownerSnapshot) repository.listPayrollItems(null) else emptyList()

        fun moduleGranted(module: String): Boolean {
            if (ownerSnapshot) return true
            if (module == AppModules.STOCK && isStockForbiddenForRole(roleSnapshot)) return false
            return modulePermissions.firstOrNull { it.module == module }?.granted ?: false
        }

        fun moduleBlocked(module: String): Boolean =
            !ownerSnapshot && modulePermissions.firstOrNull { it.module == module }?.allowed == false

        fun canAccess(module: String, roleAllows: Boolean): Boolean {
            if (ownerSnapshot) return true
            if (module == AppModules.STOCK && isStockForbiddenForRole(roleSnapshot)) return false
            if (moduleBlocked(module)) return false
            return roleAllows || moduleGranted(module)
        }

        // Every operational role needs the item/warehouse catalogues and live
        // balances for the pickers in stock, purchasing, sales and production.
        val stockToolsAllowed = roleCanUseStockTools(roleSnapshot)
        val transfersAllowed = roleCanUseTransfers(roleSnapshot)
        val productionAllowed = roleCanUseProduction(roleSnapshot)
        val stockVisible = !isStockForbiddenForRole(roleSnapshot) &&
            canAccess(AppModules.STOCK, stockToolsAllowed)
        val transfersVisible = !isStockForbiddenForRole(roleSnapshot) &&
            canAccess(AppModules.STOCK, transfersAllowed)
        val purchasingVisible = canAccess(AppModules.PURCHASING, ownerSnapshot)
        val salesVisible = canAccess(AppModules.SALES, ownerSnapshot)
        val productionVisible = canAccess(AppModules.PRODUCTION, productionAllowed)
        val catalogsVisible = ownerSnapshot || stockVisible || purchasingVisible || salesVisible ||
            productionVisible || stockToolsAllowed || productionAllowed
        val items = if (catalogsVisible) repository.listItems() else emptyList()
        val warehouses = if (catalogsVisible) repository.listWarehouses() else emptyList()
        // Production Supervisors never load the store warehouse balance.
        val loadWarehouseBalances = if (isStockForbiddenForRole(roleSnapshot)) {
            false
        } else {
            ownerSnapshot || stockVisible || purchasingVisible || salesVisible || productionVisible
        }
        val balances = if (loadWarehouseBalances) repository.listInventoryBalances(factoryId) else emptyList()
        val ledger = if (ownerSnapshot || stockVisible) repository.listStockLedger(factoryId) else emptyList()
        val transfers = if (ownerSnapshot || transfersVisible) repository.listTransfers() else emptyList()
        val purchasing = if (purchasingVisible) {
            PurchasingWorkspaceData(
                suppliers = repository.listSuppliers(factoryId),
                purchaseOrders = repository.listPurchaseOrders(factoryId),
                purchaseOrderItems = repository.listPurchaseOrderItems(factoryId),
                goodsReceipts = repository.listGoodsReceipts(factoryId),
                supplierPayments = repository.listSupplierPayments(factoryId),
                supplierBalances = repository.listSupplierBalances(factoryId),
            )
        } else {
            null
        }
        val sales = if (salesVisible) {
            SalesWorkspaceData(
                customers = repository.listCustomers(factoryId),
                salesOrders = repository.listSalesOrders(factoryId),
                salesOrderItems = repository.listSalesOrderItems(factoryId),
                salesPayments = repository.listSalesPayments(factoryId),
                deliveries = repository.listDeliveries(factoryId),
                customerBalances = repository.listCustomerBalances(factoryId),
                topDistributors = repository.listTopDistributors(factoryId),
            )
        } else {
            null
        }
        val production = if (productionVisible) {
            ProductionWorkspaceData(
                recipes = repository.listRecipes(factoryId),
                recipeIngredients = repository.listRecipeIngredients(factoryId),
                productionBatches = repository.listProductionBatches(factoryId),
                productionConsumptions = repository.listProductionConsumptions(factoryId),
                productionOutputs = repository.listProductionOutputs(factoryId),
                productionWaste = repository.listProductionWaste(factoryId),
                batchSummaries = repository.listBatchSummaries(factoryId),
                productionMaterialBalances = repository.listProductionMaterialBalances(factoryId),
                productionMaterialIssues = repository.listProductionMaterialIssues(factoryId),
            )
        } else {
            null
        }
        val owner = if (ownerSnapshot) {
            OwnerWorkspaceData(
                companyEmployees = companyEmployees,
                companyRuns = companyRuns,
                companyItems = companyItems,
                factorySnapshots = repository.listFactorySnapshots(factoryId),
                lowStockAlerts = repository.listLowStockAlerts(factoryId),
                companySnapshot = repository.companySnapshot(),
                auditLogs = repository.listRecentAuditLogs(factoryId),
                manageableProfiles = repository.listManageableProfiles(),
                penaltyRules = repository.listPenaltyRules(),
                penalties = repository.listPenalties(),
                moduleRestrictions = repository.listModuleRestrictions(),
                recordEditGrants = repository.listRecordEditGrants(null),
            )
        } else {
            null
        }
        val permissions = repository.myRecordEditPermissions(factoryId)
        return WorkspaceSnapshot(
            factories = factories,
            modulePermissions = modulePermissions,
            employees = employees,
            attendance = attendance,
            payrollRuns = payrollRuns,
            payrollItems = payrollItems,
            owner = owner,
            items = items,
            warehouses = warehouses,
            balances = balances,
            ledger = ledger,
            transfers = transfers,
            purchasing = purchasing,
            sales = sales,
            production = production,
            myRecordEditPermissions = permissions,
        )
    }

    private fun applyWorkspaceSnapshot(snapshot: WorkspaceSnapshot) {
        factories = snapshot.factories
        modulePermissions = snapshot.modulePermissions
        employees = snapshot.employees
        attendance = snapshot.attendance
        payrollRuns = snapshot.payrollRuns
        payrollItems = snapshot.payrollItems
        snapshot.owner?.let { owner ->
            companyEmployees = owner.companyEmployees
            companyRuns = owner.companyRuns
            companyItems = owner.companyItems
            factorySnapshots = owner.factorySnapshots
            lowStockAlerts = owner.lowStockAlerts
            companySnapshot = owner.companySnapshot
            auditLogs = owner.auditLogs
            manageableProfiles = owner.manageableProfiles
            penaltyRules = owner.penaltyRules
            penalties = owner.penalties
            moduleRestrictions = owner.moduleRestrictions
            recordEditGrants = owner.recordEditGrants
        }
        items = snapshot.items
        warehouses = snapshot.warehouses
        balances = snapshot.balances
        ledger = snapshot.ledger
        transfers = snapshot.transfers
        snapshot.purchasing?.let { purchasing ->
            suppliers = purchasing.suppliers
            purchaseOrders = purchasing.purchaseOrders
            purchaseOrderItems = purchasing.purchaseOrderItems
            goodsReceipts = purchasing.goodsReceipts
            supplierPayments = purchasing.supplierPayments
            supplierBalances = purchasing.supplierBalances
        }
        snapshot.sales?.let { sales ->
            customers = sales.customers
            salesOrders = sales.salesOrders
            salesOrderItems = sales.salesOrderItems
            salesPayments = sales.salesPayments
            deliveries = sales.deliveries
            customerBalances = sales.customerBalances
            topDistributors = sales.topDistributors
        }
        snapshot.production?.let { production ->
            recipes = production.recipes
            recipeIngredients = production.recipeIngredients
            productionBatches = production.productionBatches
            productionConsumptions = production.productionConsumptions
            productionOutputs = production.productionOutputs
            productionWaste = production.productionWaste
            batchSummaries = production.batchSummaries
            productionMaterialBalances = production.productionMaterialBalances
            productionMaterialIssues = production.productionMaterialIssues
        }
        myRecordEditPermissions = snapshot.myRecordEditPermissions
    }

    suspend fun load() = loadMutex.withLock {
        // Unapproved accounts never load operational data.
        if (!repository.isSignedIn() || !isApproved || isRemoved) {
            isLoading = false
            return@withLock
        }
        val roleSnapshot = role
        val ownerSnapshot = roleSnapshot == BakeryRole.OWNER
        val generation = sessionGeneration
        val factorySnapshot = selectedFactoryId
        val attendanceSnapshot = attendanceDate
        isLoading = true
        var loaded: WorkspaceSnapshot? = null
        var failure: String? = null
        try {
            loaded = withContext(Dispatchers.IO) {
                fetchWorkspace(roleSnapshot, ownerSnapshot, factorySnapshot, attendanceSnapshot)
            }
        } catch (e: BakeryException) {
            failure = e.message
        } catch (e: CancellationException) {
            isLoading = false
            throw e
        } catch (e: Exception) {
            failure = e.message?.takeIf { it.isNotBlank() }
                ?: "Unable to load bakery data. Please try again."
        }
        // A sign-out or newer session superseded this load; the atomic clear
        // already owns the visible state, so do not publish stale data.
        if (generation != sessionGeneration) return@withLock
        if (!repository.isSignedIn() || !isApproved || isRemoved) {
            commitState { isLoading = false }
            return@withLock
        }
        val snapshot = loaded
        commitState {
            if (snapshot != null) {
                applyWorkspaceSnapshot(snapshot)
                message = null
            } else {
                message = failure
            }
            isLoading = false
        }
    }

    fun selectFactory(factoryId: String?) {
        selectedFactoryId = factoryId
        scope.launch { load() }
    }

    fun updateAttendanceDate(value: String) {
        if (value.isBlank() || value == attendanceDate) return
        attendanceDate = value
        scope.launch { load() }
    }

    fun updatePayrollMonth(value: String) {
        if (value.length == 7) payrollMonth = "$value-01"
    }

    fun markAttendance(
        employee: Employee,
        status: String,
        notes: String? = null,
        onComplete: (String?) -> Unit,
    ) {
        scope.launch {
            try {
                repository.markAttendance(
                    employee.id,
                    employee.factoryId,
                    attendanceDate,
                    status,
                    notes,
                )
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to record attendance. Please try again.")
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to approve payroll. Please try again.")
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to create the payroll run. Please try again.")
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Unable to create the customer. Please try again.",
                    null,
                )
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Unable to create the supplier. Please try again.",
                    null,
                )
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
                )
                load()
                onComplete(null)
            } catch (e: BakeryException) {
                onComplete(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onComplete(e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to post the stock movement. Please try again.")
            } finally {
                isSaving = false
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
            // Invalidate any load that started for the session being closed.
            sessionGeneration += 1
            try {
                withContext(Dispatchers.IO) { repository.signOut() }
            } catch (_: Exception) {
                // Clear local state even when the network call fails.
            }
            commitState { clearWorkspaceState() }
            onComplete()
        }
    }

    private fun clearWorkspaceState() {
        isSignedIn = false
        isApproved = false
        isRemoved = false
        role = null
        email = null
        displayName = null
        factories = emptyList()
        employees = emptyList()
        attendance = emptyList()
        payrollRuns = emptyList()
        payrollItems = emptyList()
        companyEmployees = emptyList()
        companyRuns = emptyList()
        companyItems = emptyList()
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
        productionMaterialBalances = emptyList()
        productionMaterialIssues = emptyList()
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

    /** Owner provisioning: create the auth account, then approve it immediately. */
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
    }
}
