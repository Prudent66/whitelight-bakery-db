package com.whitelight.bakery.shared

/**
 * One owner-correction target with every identifying detail the owner needs to
 * tell similar records apart: number, counterparty, factory/warehouse scope,
 * line-item quantities, money total, status and date.
 */
data class OwnerCorrectionRecord(
    val id: String,
    val recordType: String,
    val typeLabel: String,
    val number: String,
    val recordDate: String,
    val status: String,
    val counterpartyLabel: String,
    val counterpartyName: String,
    val factoryLabel: String,
    val warehouseLabel: String?,
    val itemSummary: String,
    val itemSummaryShort: String,
    val amount: Double,
    val amountLabel: String,
    val method: String?,
    val reference: String?,
    val notes: String?,
    val expectedDate: String?,
    val lineCount: Int,
) {
    val statusLabel: String
        get() = status.replace('_', ' ').replaceFirstChar { it.uppercase() }

    val headline: String
        get() = "$number  |  $typeLabel  |  $statusLabel  |  $recordDate"

    val scopeLine: String
        get() = buildString {
            append(counterpartyLabel)
            append(": ")
            append(counterpartyName)
            append("  |  Factory: ")
            append(factoryLabel)
            warehouseLabel?.takeIf { it.isNotBlank() }?.let {
                append("  |  Warehouse: ")
                append(it)
            }
        }

    val amountText: String
        get() = "$amountLabel: ${formatMoney(amount)}"

    /** Multi-line label used inside the Select record dropdown. */
    val dropdownLabel: String
        get() = buildString {
            append(number)
            append("  |  ")
            append(typeLabel)
            append("  |  ")
            append(statusLabel)
            append("  |  ")
            append(recordDate)
            append('\n')
            append(scopeLine)
            append('\n')
            append(itemSummaryShort)
            append("  |  ")
            append(amountText)
            method?.replace('_', ' ')?.takeIf { it.isNotBlank() }?.let {
                append("  |  ")
                append(it)
            }
            reference?.takeIf { it.isNotBlank() }?.let {
                append("  |  Ref: ")
                append(it)
            }
        }

    /** Full detail block shown under the date filter and for the selected record. */
    val detailsText: String
        get() = buildString {
            append("Status: ")
            append(statusLabel)
            append("  |  Record date: ")
            append(recordDate)
            expectedDate?.takeIf { it.isNotBlank() }?.let {
                append("  |  Expected date: ")
                append(it)
            }
            append('\n')
            append("Counterparty: ")
            append(counterpartyLabel)
            append(" - ")
            append(counterpartyName)
            append("  |  Factory: ")
            append(factoryLabel)
            warehouseLabel?.takeIf { it.isNotBlank() }?.let {
                append("  |  Warehouse: ")
                append(it)
            }
            append('\n')
            append("Items: ")
            append(itemSummary)
            append('\n')
            append(amountLabel)
            append(": ")
            append(formatMoney(amount))
            method?.replace('_', ' ')?.takeIf { it.isNotBlank() }?.let {
                append("  |  Method: ")
                append(it)
            }
            reference?.takeIf { it.isNotBlank() }?.let {
                append("  |  Reference: ")
                append(it)
            }
            notes?.takeIf { it.isNotBlank() }?.let {
                append('\n')
                append("Notes: ")
                append(it)
            }
        }
}

private const val DROPDOWN_LINE_LIMIT = 3

private fun shortItemSummary(lines: List<String>): String =
    if (lines.size <= DROPDOWN_LINE_LIMIT) {
        lines.joinToString("; ")
    } else {
        lines.take(DROPDOWN_LINE_LIMIT).joinToString("; ") +
            " (+${lines.size - DROPDOWN_LINE_LIMIT} more)"
    }

/**
 * Builds the rich correction targets for the selected record type. Keeping this
 * in the shared module guarantees Android and Windows Desktop show identical
 * numbers, counterparties, scopes, quantities and totals.
 */
fun buildOwnerCorrectionRecords(
    recordType: String,
    items: List<Item>,
    factories: List<FactoryInfo>,
    warehouses: List<WarehouseInfo>,
    suppliers: List<Supplier>,
    customers: List<Customer>,
    purchaseOrders: List<PurchaseOrder>,
    purchaseOrderItems: List<PurchaseOrderItem>,
    goodsReceipts: List<GoodsReceipt>,
    salesOrders: List<SalesOrder>,
    salesOrderItems: List<SalesOrderItem>,
    deliveries: List<Delivery>,
    supplierPayments: List<SupplierPayment>,
    salesPayments: List<SalesPayment>,
): List<OwnerCorrectionRecord> {
    val itemsById = items.associateBy { it.id }
    val factoriesById = factories.associateBy { it.id }
    val warehousesById = warehouses.associateBy { it.id }
    val suppliersById = suppliers.associateBy { it.id }
    val customersById = customers.associateBy { it.id }
    val purchaseLinesByOrder = purchaseOrderItems.groupBy { it.purchaseOrderId }
    val salesLinesByOrder = salesOrderItems.groupBy { it.salesOrderId }
    val receiptsByOrder = goodsReceipts.groupBy { it.purchaseOrderId }
    val deliveriesByOrder = deliveries.groupBy { it.salesOrderId }

    fun factoryScopeLabel(factoryId: String): String =
        factoriesById[factoryId]?.let { "${it.code} - ${it.name}" }
            ?: "Factory ${factoryId.take(8)}"

    fun warehouseScopeLabel(warehouseIds: List<String>): String? =
        warehouseIds
            .mapNotNull { warehousesById[it] }
            .distinctBy { it.id }
            .joinToString(", ") { "${it.code} - ${it.name}" }
            .takeIf { it.isNotBlank() }

    fun quantityText(itemId: String, baseQuantity: Double): String =
        itemsById[itemId]?.let { stockBalanceText(it, baseQuantity) }
            ?: formatQuantity(baseQuantity)

    fun itemName(itemId: String): String =
        itemsById[itemId]?.name ?: "Item ${itemId.take(8)}"

    fun paymentRecord(
        id: String,
        number: String,
        date: String,
        amount: Double,
        method: String,
        reference: String?,
        notes: String?,
        counterpartyLabel: String,
        counterpartyName: String,
        factoryId: String,
    ): OwnerCorrectionRecord {
        val methodText = method.replace('_', ' ')
        val summary = "Payment via $methodText"
        return OwnerCorrectionRecord(
            id = id,
            recordType = recordType,
            typeLabel = "Supplier payment",
            number = number,
            recordDate = date,
            status = "paid",
            counterpartyLabel = counterpartyLabel,
            counterpartyName = counterpartyName,
            factoryLabel = factoryScopeLabel(factoryId),
            warehouseLabel = null,
            itemSummary = summary,
            itemSummaryShort = summary,
            amount = amount,
            amountLabel = "Amount",
            method = method,
            reference = reference,
            notes = notes,
            expectedDate = null,
            lineCount = 0,
        )
    }

    val records = when (recordType) {
        "sales_payment" -> salesPayments.map { payment ->
            paymentRecord(
                id = payment.id,
                number = payment.paymentNumber.ifBlank { payment.id.take(8) },
                date = payment.paymentDate,
                amount = payment.amount,
                method = payment.method,
                reference = payment.referenceCode ?: payment.reference,
                notes = payment.notes,
                counterpartyLabel = "Customer",
                counterpartyName = customersById[payment.customerId]
                    ?.let { "${it.code} - ${it.name}" } ?: "Customer",
                factoryId = payment.factoryId,
            ).copy(typeLabel = "Sales payment")
        }

        "supplier_payment" -> supplierPayments.map { payment ->
            paymentRecord(
                id = payment.id,
                number = payment.paymentNumber.ifBlank { payment.id.take(8) },
                date = payment.paymentDate,
                amount = payment.amount,
                method = payment.method,
                reference = payment.referenceCode ?: payment.reference,
                notes = payment.notes,
                counterpartyLabel = "Supplier",
                counterpartyName = suppliersById[payment.supplierId]
                    ?.let { "${it.code} - ${it.name}" } ?: "Supplier",
                factoryId = payment.factoryId,
            )
        }

        "sales_order" -> salesOrders.map { order ->
            val lines = salesLinesByOrder[order.id].orEmpty()
            val summaries = lines.map { line ->
                val total = line.quantityOrdered * line.unitPrice
                "${itemName(line.itemId)}: ${quantityText(line.itemId, line.quantityOrdered)} = ${formatMoney(total)}"
            }
            val fullSummary = summaries.ifEmpty { listOf("No line items recorded") }.joinToString("; ")
            val warehouseIds = deliveriesByOrder[order.id].orEmpty().map { it.warehouseId }
            OwnerCorrectionRecord(
                id = order.id,
                recordType = recordType,
                typeLabel = "Sales order",
                number = order.soNumber.ifBlank { order.id.take(8) },
                recordDate = order.orderDate,
                status = order.status,
                counterpartyLabel = "Customer",
                counterpartyName = customersById[order.customerId]
                    ?.let { "${it.code} - ${it.name}" } ?: "Customer",
                factoryLabel = factoryScopeLabel(order.factoryId),
                warehouseLabel = warehouseScopeLabel(warehouseIds),
                itemSummary = fullSummary,
                itemSummaryShort = shortItemSummary(summaries).ifBlank { "No line items recorded" },
                amount = lines.sumOf { it.quantityOrdered * it.unitPrice },
                amountLabel = "Total",
                method = null,
                reference = null,
                notes = order.notes,
                expectedDate = null,
                lineCount = lines.size,
            )
        }

        "purchase_order" -> purchaseOrders.map { order ->
            val lines = purchaseLinesByOrder[order.id].orEmpty()
            val summaries = lines.map { line ->
                val total = line.quantityOrdered * line.unitCost
                "${itemName(line.itemId)}: ${quantityText(line.itemId, line.quantityOrdered)} = ${formatMoney(total)}"
            }
            val fullSummary = summaries.ifEmpty { listOf("No line items recorded") }.joinToString("; ")
            val warehouseIds = receiptsByOrder[order.id].orEmpty().map { it.warehouseId }
            OwnerCorrectionRecord(
                id = order.id,
                recordType = recordType,
                typeLabel = "Purchase order",
                number = order.poNumber.ifBlank { order.id.take(8) },
                recordDate = order.orderDate,
                status = order.status,
                counterpartyLabel = "Supplier",
                counterpartyName = suppliersById[order.supplierId]
                    ?.let { "${it.code} - ${it.name}" } ?: "Supplier",
                factoryLabel = factoryScopeLabel(order.factoryId),
                warehouseLabel = warehouseScopeLabel(warehouseIds),
                itemSummary = fullSummary,
                itemSummaryShort = shortItemSummary(summaries).ifBlank { "No line items recorded" },
                amount = lines.sumOf { it.quantityOrdered * it.unitCost },
                amountLabel = "Total",
                method = null,
                reference = null,
                notes = order.notes,
                expectedDate = order.expectedDate,
                lineCount = lines.size,
            )
        }

        else -> emptyList()
    }

    return records.sortedWith(
        compareByDescending<OwnerCorrectionRecord> { it.recordDate }
            .thenByDescending { it.number },
    )
}
