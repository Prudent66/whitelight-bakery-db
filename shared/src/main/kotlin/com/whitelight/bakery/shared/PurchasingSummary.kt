package com.whitelight.bakery.shared

import kotlin.math.min

/** Per-order purchase values and payment allocation for cards and summaries. */
data class PurchaseOrderBalance(
    val orderedValue: Double,
    val receivedValue: Double,
    val paid: Double,
    val outstanding: Double,
)

/**
 * Allocates recorded supplier payments to that supplier's non-cancelled orders,
 * oldest order first. Payments are never linked to a single order in the
 * schema, so FIFO allocation keeps every order card internally consistent
 * instead of copying the supplier-wide balance onto each card.
 *
 * Each order exposes its own `outstanding = max(0, orderedValue - paid)`, so an
 * order can never show more outstanding than its own total. Cancelled orders
 * always show zero paid/outstanding and are skipped when payments are allocated.
 */
fun purchaseOrderBalances(
    orders: List<PurchaseOrder>,
    lines: List<PurchaseOrderItem>,
    payments: List<SupplierPayment>,
): Map<String, PurchaseOrderBalance> {
    val linesByOrder = lines.groupBy { it.purchaseOrderId }
    val result = orders.associate { order ->
        val orderLines = linesByOrder[order.id].orEmpty()
        val orderedValue = orderLines.sumOf { it.quantityOrdered * it.unitCost }
        order.id to PurchaseOrderBalance(
            orderedValue = orderedValue,
            receivedValue = orderLines.sumOf { it.quantityReceived * it.unitCost },
            paid = 0.0,
            outstanding = if (order.status == "cancelled") 0.0 else orderedValue,
        )
    }.toMutableMap()

    val paymentsBySupplier = payments.groupBy { it.supplierId }
    orders.groupBy { it.supplierId }.forEach { (supplierId, supplierOrders) ->
        var available = paymentsBySupplier[supplierId].orEmpty().sumOf { it.amount }
        supplierOrders
            .asSequence()
            .filter { it.status != "cancelled" }
            .sortedWith(compareBy<PurchaseOrder>({ it.orderDate }, { it.createdAt ?: "" }, { it.id }))
            .forEach { order ->
                val current = result.getValue(order.id)
                if (current.orderedValue <= 0.0) return@forEach
                val paid = min(available.coerceAtLeast(0.0), current.orderedValue)
                available -= paid
                result[order.id] = current.copy(
                    paid = paid,
                    outstanding = (current.orderedValue - paid).coerceAtLeast(0.0),
                )
            }
    }

    return result
}

/**
 * Names of the goods actually bought from a supplier. Receipts are preferred;
 * purchase-order lines are a fallback for approved orders that have not been
 * received yet.
 */
fun supplierGoodsName(
    supplierId: String,
    orders: List<PurchaseOrder>,
    lines: List<PurchaseOrderItem>,
    receipts: List<GoodsReceipt>,
    items: List<Item>,
): String {
    val itemByLine = lines.associate { it.id to it.itemId }
    val receiptItemIds = receipts
        .asSequence()
        .filter { it.supplierId == supplierId }
        .mapNotNull { itemByLine[it.purchaseOrderItemId] }
        .distinct()
        .toList()
    val itemIds = receiptItemIds.ifEmpty {
        val supplierOrderIds = orders
            .filter { it.supplierId == supplierId }
            .map { it.id }
            .toSet()
        lines
            .filter { it.purchaseOrderId in supplierOrderIds }
            .map { it.itemId }
            .distinct()
    }
    val names = itemIds.mapNotNull { id -> items.firstOrNull { it.id == id }?.name }.distinct()
    return names.joinToString(", ").ifBlank { "No goods recorded yet" }
}
