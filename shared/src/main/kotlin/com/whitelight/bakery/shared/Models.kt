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
    @SerialName("is_approved") val isApproved: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("is_removed") val isRemoved: Boolean = false,
)

/** Mirrors a row from public.manageable_profiles(); owner-only. */
@Serializable
data class UserProfileInfo(
    val id: String,
    val email: String? = null,
    @SerialName("full_name") val fullName: String? = null,
    val role: BakeryRole = BakeryRole.STORE_KEEPER,
    @SerialName("factory_id") val factoryId: String? = null,
    @SerialName("factory_code") val factoryCode: String? = null,
    @SerialName("factory_name") val factoryName: String? = null,
    @SerialName("is_approved") val isApproved: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("is_removed") val isRemoved: Boolean = false,
    @SerialName("all_factories") val allFactories: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("approved_at") val approvedAt: String? = null,
)

/** Mirrors public.compliance_penalty_rules (009); owner-configurable SLA + deduction. */
@Serializable
data class PenaltyRule(
    val id: String,
    @SerialName("factory_id") val factoryId: String? = null,
    val role: BakeryRole = BakeryRole.STORE_KEEPER,
    val module: String,
    @SerialName("deadline_hours") val deadlineHours: Double = 0.0,
    @SerialName("deduction_amount") val deductionAmount: Double = 0.0,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.compliance_penalties (009). */
@Serializable
data class CompliancePenalty(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("rule_id") val ruleId: String,
    @SerialName("employee_id") val employeeId: String,
    @SerialName("user_id") val userId: String? = null,
    val role: BakeryRole = BakeryRole.STORE_KEEPER,
    val module: String,
    @SerialName("period_start") val periodStart: String? = null,
    @SerialName("due_at") val dueAt: String? = null,
    val status: String = "pending",
    @SerialName("deduction_amount") val deductionAmount: Double = 0.0,
    @SerialName("payroll_item_id") val payrollItemId: String? = null,
    val notes: String? = null,
    @SerialName("applied_at") val appliedAt: String? = null,
    @SerialName("waived_at") val waivedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.user_module_restrictions (009). */
@Serializable
data class ModuleRestriction(
    val id: String,
    @SerialName("user_id") val userId: String,
    val module: String,
    @SerialName("is_blocked") val isBlocked: Boolean = true,
    val reason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors a row from public.my_module_permissions(). */
@Serializable
data class ModulePermission(
    val module: String,
    val allowed: Boolean = true,
    /**
     * True when the owner explicitly set this module to `allowed` for the
     * signed-in user (022). Lets navigation surface a module the role would
     * not normally see, while [allowed] still reflects an active block.
     */
    val granted: Boolean = false,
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
    @SerialName("created_by_name") val createdByName: String? = null,
    @SerialName("created_by_role") val createdByRole: String? = null,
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

/** Mirrors public.suppliers (004). */
@Serializable
data class Supplier(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    val code: String,
    val name: String,
    @SerialName("contact_person") val contactPerson: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val address: String? = null,
    @SerialName("payment_terms_days") val paymentTermsDays: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
)

/** Mirrors public.purchase_orders (004). */
@Serializable
data class PurchaseOrder(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("supplier_id") val supplierId: String,
    @SerialName("po_number") val poNumber: String,
    @SerialName("order_date") val orderDate: String,
    @SerialName("expected_date") val expectedDate: String? = null,
    val status: String = "draft",
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.purchase_order_items (004). */
@Serializable
data class PurchaseOrderItem(
    val id: String,
    @SerialName("purchase_order_id") val purchaseOrderId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("quantity_ordered") val quantityOrdered: Double = 0.0,
    @SerialName("quantity_received") val quantityReceived: Double = 0.0,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
)

/** Mirrors public.goods_receipts (004); each row is one received line, append-only. */
@Serializable
data class GoodsReceipt(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("supplier_id") val supplierId: String,
    @SerialName("purchase_order_id") val purchaseOrderId: String,
    @SerialName("purchase_order_item_id") val purchaseOrderItemId: String,
    @SerialName("receipt_number") val receiptNumber: String,
    @SerialName("receipt_date") val receiptDate: String,
    @SerialName("warehouse_id") val warehouseId: String,
    val quantity: Double = 0.0,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.supplier_payments (004). */
@Serializable
data class SupplierPayment(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("supplier_id") val supplierId: String,
    @SerialName("payment_number") val paymentNumber: String,
    @SerialName("payment_date") val paymentDate: String,
    val amount: Double = 0.0,
    val method: String = "bank_transfer",
    /** Legacy manual reference; kept nullable for old rows. New rows never set it. */
    val reference: String? = null,
    /** Unique database-generated REF-YYYYMM-000001 (023). */
    @SerialName("reference_code") val referenceCode: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Input line for public.create_purchase_order (jsonb item_id/quantity/unit_cost). */
@Serializable
data class PoItemInput(
    @SerialName("item_id") val itemId: String,
    val quantity: Double,
    @SerialName("unit_cost") val unitCost: Double,
)

/** Input line for public.receive_goods (jsonb purchase_order_item_id/quantity). */
@Serializable
data class ReceiptLineInput(
    @SerialName("purchase_order_item_id") val purchaseOrderItemId: String,
    val quantity: Double,
)

/**
 * One purchase-order line correction sent to
 * public.edit_purchase_order_line / public.owner_update_purchase_order.
 * Quantities and costs are stored in the item's base stock unit.
 */
@Serializable
data class PurchaseOrderLineCorrectionInput(
    @SerialName("purchase_order_item_id") val purchaseOrderItemId: String,
    @SerialName("quantity_ordered") val quantityOrdered: Double,
    @SerialName("unit_cost") val unitCost: Double,
)

/** Derived from public.supplier_balances(uuid); no stored paid flag. */
@Serializable
data class SupplierBalance(
    @SerialName("supplier_id") val supplierId: String,
    @SerialName("supplier_code") val supplierCode: String,
    @SerialName("supplier_name") val supplierName: String,
    @SerialName("received_total") val receivedTotal: Double = 0.0,
    @SerialName("paid_total") val paidTotal: Double = 0.0,
    val outstanding: Double = 0.0,
    /** Non-cancelled purchase-order value (022); falls back to received value. */
    @SerialName("ordered_total") val orderedTotal: Double = 0.0,
    /** Portion of paid_total beyond the order/goods value, never hidden. */
    val overpaid: Double = 0.0,
) {
    /** Authoritative Total / Goods total used by Purchasing, Payments and Suppliers. */
    val totalValue: Double get() = if (orderedTotal > 0.0) orderedTotal else receivedTotal
}

/** Mirrors public.customers (005): distributors are flagged and typed. */
@Serializable
data class Customer(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    val code: String,
    val name: String,
    @SerialName("customer_type") val customerType: String = "retailer",
    @SerialName("is_distributor") val isDistributor: Boolean = false,
    @SerialName("credit_limit") val creditLimit: Double = 0.0,
    @SerialName("contact_person") val contactPerson: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val address: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
)

/** Mirrors public.sales_orders (005). */
@Serializable
data class SalesOrder(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("customer_id") val customerId: String,
    @SerialName("so_number") val soNumber: String,
    @SerialName("order_date") val orderDate: String,
    val status: String = "draft",
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.sales_order_items (005). */
@Serializable
data class SalesOrderItem(
    val id: String,
    @SerialName("sales_order_id") val salesOrderId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("quantity_ordered") val quantityOrdered: Double = 0.0,
    @SerialName("quantity_delivered") val quantityDelivered: Double = 0.0,
    @SerialName("unit_price") val unitPrice: Double = 0.0,
)

/** Mirrors public.sales_payments (005). */
@Serializable
data class SalesPayment(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("customer_id") val customerId: String,
    @SerialName("payment_number") val paymentNumber: String,
    @SerialName("payment_date") val paymentDate: String,
    val amount: Double = 0.0,
    val method: String = "cash",
    /** Legacy manual reference; kept nullable for old rows. New rows never set it. */
    val reference: String? = null,
    /** Unique database-generated REF-YYYYMM-000001 (023). */
    @SerialName("reference_code") val referenceCode: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.deliveries (005); driver assignment alone never means delivered. */
@Serializable
data class Delivery(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("sales_order_id") val salesOrderId: String,
    @SerialName("customer_id") val customerId: String,
    @SerialName("sales_order_item_id") val salesOrderItemId: String,
    @SerialName("delivery_number") val deliveryNumber: String,
    @SerialName("delivery_date") val deliveryDate: String,
    @SerialName("warehouse_id") val warehouseId: String,
    val quantity: Double = 0.0,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
    @SerialName("unit_price") val unitPrice: Double = 0.0,
    @SerialName("driver_name") val driverName: String? = null,
    val status: String = "scheduled",
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Derived from public.customer_balances(uuid). */
@Serializable
data class CustomerBalance(
    @SerialName("customer_id") val customerId: String,
    @SerialName("customer_code") val customerCode: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("is_distributor") val isDistributor: Boolean = false,
    @SerialName("delivered_total") val deliveredTotal: Double = 0.0,
    @SerialName("paid_total") val paidTotal: Double = 0.0,
    val outstanding: Double = 0.0,
    @SerialName("credit_limit") val creditLimit: Double = 0.0,
)

/** Derived from public.top_distributor_sales(uuid, integer). */
@Serializable
data class TopDistributor(
    @SerialName("customer_id") val customerId: String,
    @SerialName("customer_code") val customerCode: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("delivered_value") val deliveredValue: Double = 0.0,
    val paid: Double = 0.0,
    val outstanding: Double = 0.0,
)

/** Input line for public.create_sales_order. */
@Serializable
data class SalesOrderItemInput(
    @SerialName("item_id") val itemId: String,
    val quantity: Double,
    @SerialName("unit_price") val unitPrice: Double,
)

/** Input line for public.create_delivery. */
@Serializable
data class DeliveryLineInput(
    @SerialName("sales_order_item_id") val salesOrderItemId: String,
    val quantity: Double,
)

/** Mirrors public.recipes (006). Factory comes from the dynamic factories table. */
@Serializable
data class Recipe(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    val code: String,
    val name: String,
    val description: String? = null,
    @SerialName("output_item_id") val outputItemId: String,
    @SerialName("output_quantity") val outputQuantity: Double = 0.0,
    @SerialName("is_active") val isActive: Boolean = true,
)

/** Mirrors public.recipe_ingredients (006); is_optional marks non-critical inputs. */
@Serializable
data class RecipeIngredient(
    val id: String,
    @SerialName("recipe_id") val recipeId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("item_id") val itemId: String,
    val quantity: Double = 0.0,
    @SerialName("is_optional") val isOptional: Boolean = false,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

/** Mirrors public.production_batches (006). */
@Serializable
data class ProductionBatch(
    val id: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("recipe_id") val recipeId: String,
    @SerialName("batch_number") val batchNumber: String,
    @SerialName("planned_date") val plannedDate: String,
    val status: String = "planned",
    val multiplier: Double = 1.0,
    @SerialName("planned_output_quantity") val plannedOutputQuantity: Double = 0.0,
    @SerialName("produced_quantity") val producedQuantity: Double = 0.0,
    @SerialName("input_warehouse_id") val inputWarehouseId: String,
    @SerialName("output_warehouse_id") val outputWarehouseId: String,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Mirrors public.production_consumptions (006). */
@Serializable
data class ProductionConsumption(
    val id: String,
    @SerialName("batch_id") val batchId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("recipe_ingredient_id") val recipeIngredientId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("planned_quantity") val plannedQuantity: Double = 0.0,
    @SerialName("consumed_quantity") val consumedQuantity: Double = 0.0,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
    @SerialName("is_optional") val isOptional: Boolean = false,
    val status: String = "pending",
)

/** Mirrors public.production_outputs (006). */
@Serializable
data class ProductionOutput(
    val id: String,
    @SerialName("batch_id") val batchId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("planned_quantity") val plannedQuantity: Double = 0.0,
    @SerialName("produced_quantity") val producedQuantity: Double = 0.0,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
    val status: String = "pending",
)

/** Mirrors public.production_waste (006). */
@Serializable
data class ProductionWaste(
    val id: String,
    @SerialName("batch_id") val batchId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("warehouse_id") val warehouseId: String,
    val quantity: Double = 0.0,
    val reason: String? = null,
    @SerialName("unit_cost") val unitCost: Double = 0.0,
    val status: String = "pending",
    @SerialName("created_at") val createdAt: String? = null,
)

/**
 * Mirrors public.production_material_balances() (023): raw materials that have
 * been issued by the store and approved by the production supervisor. This is
 * the only balance production batches may consume; it is separate from the
 * store keeper's inventory_balances.
 */
@Serializable
data class ProductionMaterialBalance(
    @SerialName("item_id") val itemId: String,
    @SerialName("item_code") val itemCode: String,
    @SerialName("item_name") val itemName: String,
    @SerialName("item_kind") val itemKind: String = "raw_material",
    @SerialName("item_unit") val itemUnit: String = "pcs",
    val quantity: Double = 0.0,
    @SerialName("weighted_avg_cost") val weightedAvgCost: Double = 0.0,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/**
 * Mirrors public.production_material_issue_receipts() (023). One row is one
 * store->production receipt shared by the store keeper and the supervisor.
 */
@Serializable
data class ProductionMaterialIssue(
    @SerialName("issue_id") val issueId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("issue_number") val issueNumber: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("item_code") val itemCode: String,
    @SerialName("item_name") val itemName: String,
    @SerialName("item_unit") val itemUnit: String,
    @SerialName("warehouse_id") val warehouseId: String,
    val quantity: Double = 0.0,
    @SerialName("issue_date") val issueDate: String,
    val status: String = "pending_approval",
    val notes: String? = null,
    @SerialName("issued_by") val issuedBy: String? = null,
    @SerialName("issued_by_name") val issuedByName: String? = null,
    @SerialName("issued_by_role") val issuedByRole: String? = null,
    @SerialName("issued_at") val issuedAt: String? = null,
    @SerialName("approved_by") val approvedBy: String? = null,
    @SerialName("approved_by_name") val approvedByName: String? = null,
    @SerialName("approved_by_role") val approvedByRole: String? = null,
    @SerialName("approved_at") val approvedAt: String? = null,
    @SerialName("rejected_by") val rejectedBy: String? = null,
    @SerialName("rejected_by_name") val rejectedByName: String? = null,
    @SerialName("rejected_by_role") val rejectedByRole: String? = null,
    @SerialName("rejected_at") val rejectedAt: String? = null,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/**
 * Mirrors public.production_to_sales_balances() (029): finished production
 * output approved into the Sales Manager's available balance. Separate from
 * the store warehouse balance and the production raw-material balance.
 */
@Serializable
data class ProductionToSalesBalance(
    @SerialName("item_id") val itemId: String,
    @SerialName("item_code") val itemCode: String,
    @SerialName("item_name") val itemName: String,
    @SerialName("item_kind") val itemKind: String = "finished_product",
    @SerialName("item_unit") val itemUnit: String = "pcs",
    val quantity: Double = 0.0,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/**
 * Mirrors public.production_to_sales_issue_receipts() (029). One row is one
 * production -> sales receipt shared by the production supervisor and the
 * Sales Manager (stored role `sales_delivery_officer`).
 */
@Serializable
data class ProductionToSalesIssue(
    @SerialName("issue_id") val issueId: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("issue_number") val issueNumber: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("item_code") val itemCode: String,
    @SerialName("item_name") val itemName: String,
    @SerialName("item_unit") val itemUnit: String,
    val quantity: Double = 0.0,
    val unit: String? = null,
    @SerialName("issue_date") val issueDate: String,
    @SerialName("sending_destination") val sendingDestination: String = "",
    @SerialName("receiving_destination") val receivingDestination: String = "",
    val status: String = "pending",
    val notes: String? = null,
    @SerialName("issued_by") val issuedBy: String? = null,
    @SerialName("issued_by_name") val issuedByName: String? = null,
    @SerialName("issued_by_role") val issuedByRole: String? = null,
    @SerialName("issued_at") val issuedAt: String? = null,
    @SerialName("approved_by") val approvedBy: String? = null,
    @SerialName("approved_by_name") val approvedByName: String? = null,
    @SerialName("approved_by_role") val approvedByRole: String? = null,
    @SerialName("approved_at") val approvedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Derived from public.production_batch_summaries(uuid). */
@Serializable
data class BatchSummary(
    @SerialName("batch_id") val batchId: String,
    @SerialName("batch_number") val batchNumber: String,
    @SerialName("factory_id") val factoryId: String,
    @SerialName("planned_output") val plannedOutput: Double = 0.0,
    @SerialName("produced_quantity") val producedQuantity: Double = 0.0,
    @SerialName("consumed_cost") val consumedCost: Double = 0.0,
    @SerialName("waste_quantity") val wasteQuantity: Double = 0.0,
    @SerialName("yield_pct") val yieldPct: Double = 0.0,
    @SerialName("cost_per_unit") val costPerUnit: Double = 0.0,
)

/** Input line for public.create_recipe. */
@Serializable
data class RecipeIngredientInput(
    @SerialName("item_id") val itemId: String,
    val quantity: Double,
    @SerialName("is_optional") val isOptional: Boolean = false,
)

/** Input line for public.complete_production_batch. */
@Serializable
data class WasteLineInput(
    @SerialName("item_id") val itemId: String,
    val quantity: Double,
    val reason: String? = null,
)

/** Mirrors one row of public.factory_snapshots(uuid). */
@Serializable
data class FactorySnapshot(
    @SerialName("factory_id") val factoryId: String,
    @SerialName("factory_code") val factoryCode: String,
    @SerialName("factory_name") val factoryName: String,
    @SerialName("stock_value") val stockValue: Double = 0.0,
    @SerialName("low_stock_items") val lowStockItems: Long = 0,
    @SerialName("purchasing_spend") val purchasingSpend: Double = 0.0,
    @SerialName("supplier_payables") val supplierPayables: Double = 0.0,
    @SerialName("sales_revenue") val salesRevenue: Double = 0.0,
    @SerialName("customer_receivables") val customerReceivables: Double = 0.0,
    @SerialName("production_output") val productionOutput: Double = 0.0,
    @SerialName("production_waste") val productionWaste: Double = 0.0,
    @SerialName("payroll_net") val payrollNet: Double = 0.0,
    @SerialName("attendance_today") val attendanceToday: Long = 0,
    @SerialName("active_staff") val activeStaff: Long = 0,
)

/** Mirrors public.company_snapshot() — owner-only company-wide totals. */
@Serializable
data class CompanySnapshot(
    @SerialName("factory_count") val factoryCount: Int = 0,
    @SerialName("stock_value") val stockValue: Double = 0.0,
    @SerialName("low_stock_items") val lowStockItems: Long = 0,
    @SerialName("purchasing_spend") val purchasingSpend: Double = 0.0,
    @SerialName("supplier_payables") val supplierPayables: Double = 0.0,
    @SerialName("sales_revenue") val salesRevenue: Double = 0.0,
    @SerialName("customer_receivables") val customerReceivables: Double = 0.0,
    @SerialName("production_output") val productionOutput: Double = 0.0,
    @SerialName("production_waste") val productionWaste: Double = 0.0,
    @SerialName("payroll_net") val payrollNet: Double = 0.0,
    @SerialName("attendance_today") val attendanceToday: Long = 0,
    @SerialName("active_staff") val activeStaff: Long = 0,
)

/** Mirrors a capped row from public.low_stock_alerts(uuid, integer). */
@Serializable
data class LowStockAlert(
    @SerialName("factory_id") val factoryId: String,
    @SerialName("factory_code") val factoryCode: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("item_code") val itemCode: String,
    @SerialName("item_name") val itemName: String,
    @SerialName("warehouse_id") val warehouseId: String,
    @SerialName("warehouse_code") val warehouseCode: String,
    val quantity: Double = 0.0,
    @SerialName("reorder_threshold") val reorderThreshold: Double = 0.0,
)

/** Mirrors public.record_edit_grants (018): temporary owner-issued edit access. */
@Serializable
data class RecordEditGrant(
    val id: String,
    @SerialName("record_type") val recordType: String,
    @SerialName("factory_id") val factoryId: String? = null,
    val role: BakeryRole? = null,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("allow_once") val allowOnce: Boolean = true,
    @SerialName("granted_by") val grantedBy: String? = null,
    @SerialName("granted_at") val grantedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("consumed_at") val consumedAt: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("revoked_at") val revokedAt: String? = null,
    val notes: String? = null,
)

/**
 * Mirrors the JSON returned by public.my_record_edit_permissions (021).
 * [expiresAtMs] lets the client hide Edit controls the moment a 5-60 minute
 * grant expires instead of waiting for a full data refresh.
 */
@Serializable
data class RecordEditPermission(
    val allowed: Boolean = false,
    @SerialName("expires_at_ms") val expiresAtMs: Long? = null,
)

/** Mirrors a capped row from public.recent_audit_logs(integer, uuid). */
@Serializable
data class AuditLogEntry(
    val id: Long,
    @SerialName("actor_label") val actorLabel: String,
    val action: String,
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_id") val entityId: String? = null,
    @SerialName("factory_id") val factoryId: String? = null,
    @SerialName("factory_code") val factoryCode: String? = null,
    val details: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Local, in-memory auth state. Never persisted or bundled with secrets. */

class AuthSession {
    var accessToken: String? = null

    /**
     * GoTrue refresh token. Kept only in memory, exactly like the access token.
     * It lets the repository refresh an expired JWT before an RPC instead of
     * surfacing a raw 401 to the operator.
     */
    var refreshToken: String? = null

    /** Epoch millis when [accessToken] was issued/received; used for proactive refresh. */
    var accessTokenIssuedAtMs: Long = 0L

    var userId: String? = null
    var role: BakeryRole? = null
    var factoryId: String? = null
    var email: String? = null
    var fullName: String? = null
    var isApproved: Boolean = false
    var isRemoved: Boolean = false

    /** Approved non-owner with no factory is scoped to every factory. */
    var allFactories: Boolean = false

    fun clear() {
        accessToken = null
        refreshToken = null
        accessTokenIssuedAtMs = 0L
        userId = null
        role = null
        factoryId = null
        email = null
        fullName = null
        isApproved = false
        isRemoved = false
        allFactories = false
    }
}

/**
 * User-facing failure. [isTimeout] is true when the request timed out on the
 * client; the server may already have committed the change, so callers must
 * treat such failures as "outcome unknown" rather than a hard failure.
 */
open class BakeryException(
    message: String,
    val isTimeout: Boolean = false,
) : Exception(message)

/** A 401 from PostgREST/GoTrue; the repository attempts one token refresh and retry. */
class BakeryAuthException(message: String) : BakeryException(message)

/** Exact warning shown whenever a payment would push Total Paid past Total Balance. */
const val TOTAL_PAID_EXCEEDS_BALANCE_MESSAGE =
    "The Total Paid must not be greater than the Total Balance."

/** Formats a payment amount/balance for user-facing overpayment messages. */
fun formatPaymentBalance(value: Double): String {
    val format = java.text.NumberFormat.getNumberInstance(java.util.Locale.US)
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    return format.format(value)
}

/** Remaining balance that can still be paid (never negative). */
fun remainingPaymentBalance(totalBalance: Double, totalPaid: Double): Double =
    (totalBalance - totalPaid).coerceAtLeast(0.0)

/** Overpayment error with the remaining balance, or null when the amount fits. */
fun paymentOverpaymentError(amount: Double, remainingBalance: Double): String? {
    val remaining = remainingBalance.coerceAtLeast(0.0)
    if (amount <= 0.0 || amount <= remaining) return null
    return "$TOTAL_PAID_EXCEEDS_BALANCE_MESSAGE Remaining balance: ${formatPaymentBalance(remaining)}."
}

/** Stock, ledger and transfers are never available to Production Supervisors. */
fun isStockForbiddenForRole(role: BakeryRole?): Boolean =
    role == BakeryRole.PRODUCTION_SUPERVISOR

/** The three roles allowed to use Staff / Attendance / Payroll tools on Android. */
fun canUseWorkforceTools(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER

/** Roles allowed to see warehouse stock / ledger and post stock movements. */
fun canUseStockTools(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.STORE_KEEPER

/**
 * Roles allowed to see and create inter-factory transfers by default. The UI
 * also honours an explicit non-blocked per-user stock module grant.
 */
fun canUseTransfers(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.STORE_KEEPER

/** Only the owner may move stock across factories. */
fun canApproveTransfers(role: BakeryRole?): Boolean = role == BakeryRole.OWNER

/** Roles with any purchasing visibility: read suppliers, POs, receipts and payments. */
fun canUsePurchasing(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.STORE_KEEPER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER

/** Who may create purchase orders and post goods receipts. */
fun canCreatePurchaseOrders(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.STORE_KEEPER

/** Who may approve/cancel purchase orders and maintain suppliers. */
fun canApprovePurchaseOrders(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER || role == BakeryRole.FACTORY_MANAGER

/** Supplier payments are recorded only by owner or accounts/payroll officer. */
fun canRecordSupplierPayments(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER || role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER

/** Roles with sales visibility. */
fun canUseSales(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER

/** Who may create sales orders and schedule/dispatch/complete deliveries. */
fun canCreateSalesOrders(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER

/** Who may confirm/cancel sales orders. */
fun canConfirmSalesOrders(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER || role == BakeryRole.FACTORY_MANAGER

/** Who may record customer payments. */
fun canRecordSalesPayments(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.ACCOUNTS_PAYROLL_OFFICER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER

/** Roles with production visibility: read recipes, batches, outputs and waste. */
fun canUseProduction(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR ||
        role == BakeryRole.STORE_KEEPER

/** Who may create recipes and run batches (store_keeper is read-only here). */
fun canManageProduction(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR

/**
 * Who may send store raw materials to production as a pending issue.
 * The owner may dispatch for any factory; a store keeper or factory manager
 * is strictly scoped to the factory assigned on their profile (enforced again
 * by the RPC).
 */
fun canIssueProductionMaterials(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.STORE_KEEPER

/** Who may accept (approve) or reject a store -> production raw material issue. */
fun canApproveProductionMaterials(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR

/**
 * Who may send finished production output to the Sales Manager as a pending
 * receipt. The owner may issue for any factory; a production supervisor or
 * factory manager is strictly scoped to the factory assigned on their profile
 * (enforced again by the RPC).
 */
fun canIssueProductionOutputToSales(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.PRODUCTION_SUPERVISOR

/** Who may accept (approve) a production -> sales finished-output receipt. */
fun canApproveProductionOutputToSales(role: BakeryRole?): Boolean =
    role == BakeryRole.OWNER ||
        role == BakeryRole.FACTORY_MANAGER ||
        role == BakeryRole.SALES_DELIVERY_OFFICER

/**
 * The Sales Manager role. The database stores it as `sales_delivery_officer`
 * (the only sales role in public.user_role); its scope is restricted to the
 * Sales dashboard, the production output balance and the production -> sales
 * receipts.
 */
fun isSalesManagerRole(role: BakeryRole?): Boolean =
    role == BakeryRole.SALES_DELIVERY_OFFICER

/** Audit trail inspection is owner-only in the UI (SQL still scopes factory reads). */
fun canViewAuditTrail(role: BakeryRole?): Boolean = role == BakeryRole.OWNER

/** Human-readable role labels for approval and report screens. */
fun BakeryRole.label(): String = when (this) {
    BakeryRole.OWNER -> "Owner"
    BakeryRole.FACTORY_MANAGER -> "Factory Manager"
    BakeryRole.PRODUCTION_SUPERVISOR -> "Production Supervisor"
    BakeryRole.STORE_KEEPER -> "Store Keeper"
    BakeryRole.SALES_DELIVERY_OFFICER -> "Sales / Delivery Officer"
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER -> "Accounts / Payroll Officer"
}

val ASSIGNABLE_ROLES: List<BakeryRole> = BakeryRole.entries.toList()

/** App modules that the owner may restrict per user. */
object AppModules {
    const val PAYROLL = "payroll"
    const val STOCK = "stock"
    const val PURCHASING = "purchasing"
    const val SALES = "sales"
    const val PRODUCTION = "production"
    const val REPORTS = "reports"
    const val ALL = "all"
    val ALL_MODULES = listOf(PAYROLL, STOCK, PURCHASING, SALES, PRODUCTION, REPORTS)

    /** Data-entry modules for which salary deduction rules can be configured. */
    val PENALTY_MODULES = listOf("attendance", STOCK, PURCHASING, SALES, PRODUCTION)
}

/** Android tab/module mapping for permission checks. */
fun appModuleForTab(tab: String): String? = when (tab) {
    "Staff", "Attendance", "Payroll" -> AppModules.PAYROLL
    "Stock", "Ledger", "Transfers" -> AppModules.STOCK
    "Purchasing" -> AppModules.PURCHASING
    "Sales" -> AppModules.SALES
    "Production" -> AppModules.PRODUCTION
    "Reports" -> AppModules.REPORTS
    else -> null
}

/** Human-readable label for a public.profiles.role value stored on a record. */
fun roleDisplayLabel(role: String?): String? {
    val normalized = role?.trim()?.lowercase().orEmpty()
    if (normalized.isEmpty()) return null
    return when (normalized) {
        "owner" -> "Owner"
        "factory_manager" -> "Factory Manager"
        "production_supervisor" -> "Production Supervisor"
        "store_keeper" -> "Store Keeper"
        "sales_delivery_officer" -> "Sales Manager"
        "accounts_payroll_officer" -> "Accounts / Payroll Officer"
        else -> normalized.split('_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
    }
}

/** Display the real actor name and role captured from the database row. */
fun receiptActorLabel(name: String?, role: String?): String {
    val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
    val cleanRole = roleDisplayLabel(role)
    return when {
        cleanName != null && cleanRole != null -> "$cleanName ($cleanRole)"
        cleanName != null -> cleanName
        cleanRole != null -> cleanRole
        else -> "Unknown"
    }
}
