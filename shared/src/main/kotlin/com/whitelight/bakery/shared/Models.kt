package com.whitelight.bakery.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Mirrors the public.user_role Postgres enum (001) and the Android UserRole enum. */
@Serializable
enum class BakeryRole {
    @SerialName("owner") OWNER,
    @SerialName("factory_manager") FACTORY_MANAGER,
    @SerialName("production_supervisor") PRODUCTION_SUPERVISOR,
    @SerialName("store_keeper") STORE_KEEPER,
    @SerialName("sales_delivery_officer") SALES_DELIVERY_OFFICER,
    @SerialName("accounts_payroll_officer") ACCOUNTS_PAYROLL_OFFICER;
}

/** Mirrors public.factories (001). */
@Serializable
data class FactoryInfo(
    val id: String,
    val code: String,
    val name: String,
    @SerialName("is_active") val isActive: Boolean = true,
)

/** Mirrors public.profiles (001). */
@Serializable
data class StaffProfile(
    val id: String,
    @SerialName("full_name") val fullName: String? = null,
    val role: BakeryRole = BakeryRole.STORE_KEEPER,
    @SerialName("factory_id") val factoryId: String? = null,
)

/** Mirrors public.employees (002). */
@Serializable
data class Employee(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("employee_code") val employeeCode: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("role_title") val roleTitle: String,
    val phone: String? = null,
    @SerialName("base_salary") val baseSalary: Double = 0.0,
    val status: String = "active",
)

/** Mirrors public.attendance_records (002); rows are append-only. */
@Serializable
data class AttendanceRecord(
    val id: String,
    @SerialName("employee_id") val employeeId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("work_date") val workDate: String,
    val status: String,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.payroll_runs (002). Never auto-marked paid. */
@Serializable
data class PayrollRun(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("period_month") val periodMonth: String,
    val status: String = "draft",
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.payroll_items (002). */
@Serializable
data class PayrollItem(
    val id: String,
    @SerialName("payroll_run_id") val payrollRunId: String,
    @SerialName("employee_id") val employeeId: String,
    @SerialName("basic_pay") val basicPay: Double = 0.0,
    val allowances: Double = 0.0,
    val deductions: Double = 0.0,
    @SerialName("net_pay") val netPay: Double = 0.0,
)

/** Mirrors public.items (003): raw materials, finished products, future items. */
@Serializable
data class Item(
    val id: String,
    val code: String,
    val name: String,
    val kind: String,
    val unit: String,
    @SerialName("reorder_threshold") val reorderThreshold: Double = 0.0,
    @SerialName("is_optional") val isOptional: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = true,
)

/** Mirrors public.warehouses (001), used when choosing transfer warehouses. */
@Serializable
data class WarehouseInfo(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    val code: String,
    val name: String,
    @SerialName("is_main") val isMain: Boolean = false,
)

/** Mirrors public.inventory_balances (003): per-warehouse qty + weighted-average cost. */
@Serializable
data class InventoryBalance(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("warehouse_id") val warehouseId: String,
    @SerialName("item_id") val itemId: String,
    val quantity: Double = 0.0,
    @SerialName("weighted_avg_cost") val weightedAvgCost: Double = 0.0,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** Mirrors public.stock_ledger (003): append-only movement history. */
@Serializable
data class StockLedgerEntry(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("warehouse_id") val warehouseId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("movement_type") val movementType: String,
    @SerialName("quantity_change") val quantityChange: Double = 0.0,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
    @SerialName("balance_after") val balanceAfter: Double = 0.0,
    @SerialName("reference_type") val referenceType: String? = null,
    @SerialName("reference_id") val referenceId: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.inter_factory_transfers (003). */
@Serializable
data class InterFactoryTransfer(
    val id: String,
    @SerialName("reference_code") val referenceCode: String,
    @SerialName("item_id") val itemId: String,
    val quantity: Double = 0.0,
    @SerialName("source_factory_id") val sourceFactoryId: String,
    @SerialName("source_warehouse_id") val sourceWarehouseId: String,
    @SerialName("destination_factory_id") val destinationFactoryId: String,
    @SerialName("destination_warehouse_id") val destinationWarehouseId: String,
    val status: String = "pending",
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Local, in-memory auth state. Never persisted or bundled with secrets. */
class AuthSession {
    var accessToken: String? = null
    var role: BakeryRole? = null
    var factoryId: String? = null
    var email: String? = null
    var fullName: String? = null

    fun clear() {
        accessToken = null
        role = null
        factoryId = null
        email = null
        fullName = null
    }
}

class BakeryException(message: String) : Exception(message)

/** The three roles allowed to use Staff / Attendance / Payroll tools on Android. */
fun canUseWorkforceTools(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER

/** Roles allowed to see stock and raise inter-factory transfer requests. */
fun canUseStockTools(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR ||
        role == BakeryRole.STORE_KEEPER

/** Only the owner may move stock across factories. */
fun canApproveTransfers(role: BakeryRole?): Boolean = role == BakeryRole.OWNER
