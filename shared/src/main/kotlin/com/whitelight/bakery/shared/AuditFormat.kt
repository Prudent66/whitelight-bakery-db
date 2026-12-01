package com.whitelight.bakery.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Turns raw audit details JSON into short, human-readable label/value pairs. */
object AuditFormat {
    private val keyLabels = mapOf(
        "role" to "Role",
        "module" to "Module",
        "deadline_hours" to "Deadline hours",
        "deduction_amount" to "Deduction amount",
        "hours" to "Hours",
        "amount" to "Amount",
        "quantity" to "Quantity",
        "unit_cost" to "Unit cost",
        "factory" to "Factory",
        "factory_code" to "Factory",
        "warehouse" to "Warehouse",
        "source_warehouse" to "From",
        "destination_warehouse" to "To",
        "item" to "Item",
        "supplier" to "Supplier",
        "customer" to "Customer",
        "payment_method" to "Method",
        "method" to "Method",
        "reference" to "Reference",
        "reason" to "Reason",
        "status" to "Status",
        "active" to "Active",
        "is_active" to "Active",
        "employee" to "Employee",
        "work_date" to "Work date",
        "period_month" to "Period",
        "paid" to "Paid",
    )

    private fun label(key: String): String =
        keyLabels[key] ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }

    private fun humanValue(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.equals("true", ignoreCase = true) -> "Yes"
            trimmed.equals("false", ignoreCase = true) -> "No"
            trimmed.matches(Regex("-?\\d+\\.0+")) -> trimmed.substringBefore('.')
            trimmed.contains('_') -> trimmed.replace('_', ' ').replaceFirstChar { it.uppercase() }
            else -> trimmed
        }
    }

    private fun render(value: kotlinx.serialization.json.JsonElement): String {
        return when (value) {
            is JsonPrimitive -> humanValue(value.content)
            is JsonArray -> value.joinToString(", ") { render(it) }
            is JsonObject -> value.entries.joinToString(", ") { "${label(it.key)}: ${render(it.value)}" }
            else -> value.toString()
        }
    }

    /** Returns an empty list for blank details, labelled pairs for JSON, or a Details fallback. */
    fun entries(details: String?): List<Pair<String, String>> {
        val raw = details?.trim().takeUnless { it.isNullOrEmpty() } ?: return emptyList()
        if (!raw.startsWith("{")) return listOf("Details" to raw)
        return runCatching {
            val obj = Json.parseToJsonElement(raw) as? JsonObject ?: return emptyList()
            obj.entries.map { (key, value) -> label(key) to render(value) }
        }.getOrElse { listOf("Details" to raw) }
    }

    /** `create_penalty_rule` -> `Create penalty rule`. */
    fun action(raw: String): String = raw
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }
}