package com.whitelight.bakery.shared

import kotlin.math.round

/**
 * Raw materials are counted in physical packaging units in the bakery, not
 * weighed on the app. This file is the single source of truth for the dynamic
 * quantity headers, unit-price helper labels, pack sizes and totals shared by
 * the Android and Windows desktop clients.
 */
enum class PackagingKind {
    FLOUR_SUGAR,
    SALT,
    OIL,
    PIECE,
    CRATE,
    GENERIC,
}

/**
 * Describes how one physical pack of an item maps to the item's base unit.
 *
 * Example: a 50 kg bag of flour has [unitsPerPack] = 50 and [baseUnit] = "kg".
 * A 20 L gallon of oil has [unitsPerPack] = 20 and [baseUnit] = "litre".
 */
data class PackagingSpec(
    val kind: PackagingKind,
    val itemCode: String,
    val quantityHeader: String,
    val unitPriceLabel: String,
    val packSizeLabel: String,
    val baseUnit: String,
    val unitsPerPack: Double,
    val supportsBagSize: Boolean = false,
    val supportsGallonSize: Boolean = false,
)

/** Eggs are counted by crate; a standard crate holds 30 eggs. */
const val EGGS_PER_CRATE = 30.0

/** Salt is bought in 25 kg bags unless a site uses a different supplier pack. */
const val SALT_KG_PER_BAG = 25.0

fun packagingSpecFor(
    item: Item,
    bagSizeKg: Double = 50.0,
    litresPerGallon: Double = 20.0,
): PackagingSpec {
    val code = item.code.trim().uppercase()
    val name = item.name.trim().lowercase()
    val baseUnit = item.unit.trim().ifBlank { "unit" }

    // Finished goods are counted as pieces, never converted through a raw
    // material pack size just because their product name contains a word such
    // as "sugar" or "butter".
    if (item.kind == "finished_product" || code.startsWith("FG-")) {
        return PackagingSpec(
            kind = PackagingKind.GENERIC,
            itemCode = item.code,
            quantityHeader = "How many $baseUnit",
            unitPriceLabel = "Unit price (per $baseUnit)",
            packSizeLabel = baseUnit,
            baseUnit = baseUnit,
            unitsPerPack = 1.0,
        )
    }

    return when {
        code == "RAW-FLOUR" || code == "RAW-SUGAR" ||
            name.contains("flour") || name.contains("sugar") -> {
            val size = bagSizeKg.takeIf { it > 0.0 } ?: 50.0
            PackagingSpec(
                kind = PackagingKind.FLOUR_SUGAR,
                itemCode = item.code,
                quantityHeader = "How many bags",
                unitPriceLabel = "Unit price (per bag)",
                packSizeLabel = "${formatPackSize(size)} bag",
                baseUnit = baseUnit.ifBlank { "kg" },
                unitsPerPack = size,
                supportsBagSize = true,
            )
        }

        code == "RAW-SALT" || name.contains("salt") -> PackagingSpec(
            kind = PackagingKind.SALT,
            itemCode = item.code,
            quantityHeader = "How many bags",
            unitPriceLabel = "Unit price (per bag)",
            packSizeLabel = "bag",
            baseUnit = baseUnit.ifBlank { "kg" },
            unitsPerPack = SALT_KG_PER_BAG,
        )

        code == "RAW-OIL" || name.contains("oil") -> {
            val size = litresPerGallon.takeIf { it > 0.0 } ?: 20.0
            PackagingSpec(
                kind = PackagingKind.OIL,
                itemCode = item.code,
                quantityHeader = "How many gallons",
                unitPriceLabel = "Unit price (per gallon)",
                packSizeLabel = "${formatPackSize(size)}L gallon",
                baseUnit = baseUnit.ifBlank { "litre" },
                unitsPerPack = size,
                supportsGallonSize = true,
            )
        }

        code == "RAW-YEAST" || code == "RAW-BUTTER" ||
            name.contains("yeast") || name.contains("butter") -> PackagingSpec(
            kind = PackagingKind.PIECE,
            itemCode = item.code,
            quantityHeader = "How many pcs",
            unitPriceLabel = "Unit price (per pc)",
            packSizeLabel = "pc",
            baseUnit = baseUnit.ifBlank { "kg" },
            unitsPerPack = 1.0,
        )

        code == "RAW-EGGS" || name.contains("egg") -> PackagingSpec(
            kind = PackagingKind.CRATE,
            itemCode = item.code,
            quantityHeader = "How many crates",
            unitPriceLabel = "Unit price (per crate)",
            packSizeLabel = "crate",
            baseUnit = baseUnit.ifBlank { "pcs" },
            unitsPerPack = EGGS_PER_CRATE,
        )

        else -> PackagingSpec(
            kind = PackagingKind.GENERIC,
            itemCode = item.code,
            quantityHeader = "How many $baseUnit",
            unitPriceLabel = "Unit price (per $baseUnit)",
            packSizeLabel = baseUnit,
            baseUnit = baseUnit,
            unitsPerPack = 1.0,
        )
    }
}

/** Count x unit price. The UI displays this immediately under the fields. */
fun packagingTotal(count: Double, unitPrice: Double): Double = count * unitPrice

/** Convert a physical packaging count into the item's base stock unit. */
fun packagingBaseQuantity(spec: PackagingSpec, count: Double): Double =
    count * spec.unitsPerPack

/** Convert a price per pack into a price per base stock unit. */
fun packagingBaseUnitCost(spec: PackagingSpec, unitPricePerPack: Double): Double =
    if (spec.unitsPerPack > 0.0) unitPricePerPack / spec.unitsPerPack else unitPricePerPack

/** Convert a stored base-unit cost back into the price shown per physical pack. */
fun packagingDisplayUnitPrice(item: Item, baseUnitCost: Double): Double =
    baseUnitCost * packagingSpecFor(item).unitsPerPack

/** Clean plural unit label (no container size such as "20L gallon" or "50 bag"). */
fun packagingUnitLabel(spec: PackagingSpec): String = when (spec.kind) {
    PackagingKind.FLOUR_SUGAR -> "bags"
    PackagingKind.SALT -> "bags"
    PackagingKind.OIL -> "gallons"
    PackagingKind.CRATE -> "crates"
    PackagingKind.PIECE -> "pcs"
    PackagingKind.GENERIC -> {
        val unit = spec.baseUnit.trim().ifBlank { "unit" }
        if (unit.equals("unit", ignoreCase = true)) "units" else unit
    }
}

/** Human-readable packaging metadata stored in notes / ledger metadata. */
fun packagingNote(
    spec: PackagingSpec,
    count: Double,
    unitPricePerPack: Double,
    includeBaseQuantity: Boolean = false,
): String {
    val total = packagingTotal(count, unitPricePerPack)
    val baseQty = packagingBaseQuantity(spec, count)
    val prefix = "Total: ${formatQuantity(count)} ${packagingUnitLabel(spec)} " +
        "× ${formatMoney(unitPricePerPack)} = ${formatMoney(total)}"
    return if (includeBaseQuantity) {
        "$prefix; stock quantity ${formatQuantity(baseQty)} ${spec.baseUnit}"
    } else {
        prefix
    }
}

/** Join the user's notes with the generated packaging metadata. */
fun withPackagingNote(userNotes: String?, packaging: String): String =
    listOfNotNull(userNotes?.trim()?.takeIf { it.isNotBlank() }, packaging)
        .joinToString(" | ")

/**
 * Strips legacy "Packaging: ..." segments from stored notes before display so
 * old receipts never show container strings such as "20L gallon" or "/pack".
 */
fun cleanPackagingNoteText(notes: String?): String? =
    notes
        ?.split("|")
        ?.map { it.trim() }
        ?.filterNot { it.startsWith("Packaging:") }
        ?.filter { it.isNotBlank() }
        ?.joinToString(" | ")
        ?.takeIf { it.isNotBlank() }

/** Clean "<whole count> <unit>" summary, e.g. "10 gallons" or "10 bags". */
fun cleanIssueQuantityText(item: Item, baseQuantity: Double): String =
    "${stockDisplayWholeQuantity(item, baseQuantity)} ${packagingUnitLabel(packagingSpecFor(item))}"

/**
 * Human-readable unit label for an item's live stock balance. Flour and sugar
 * are counted in sacks, oil in gallons, eggs in crates and salt in bags; piece
 * items use pcs and everything else falls back to the item's own base unit.
 */
fun stockUnitLabel(item: Item): String {
    val spec = packagingSpecFor(item)
    return when (spec.kind) {
        PackagingKind.FLOUR_SUGAR -> "bags"
        PackagingKind.OIL -> "Gallons"
        PackagingKind.CRATE -> "Crate"
        PackagingKind.SALT -> "Bags"
        PackagingKind.PIECE -> "pcs"
        PackagingKind.GENERIC -> spec.baseUnit
            .takeIf { !it.equals("kg", ignoreCase = true) }
            ?: "units"
    }
}

/**
 * Convert the live ledger quantity (always stored in the item's base unit,
 * e.g. kg or litres) into the physical packaging count shown to the user.
 *
 * Flour/sugar bags, salt bags, oil gallons and egg crates are all divisible
 * into packs. Piece items and generic items already match their base unit, so
 * they pass through unchanged.
 */
fun stockDisplayQuantity(item: Item, availableBaseQuantity: Double): Double {
    val spec = packagingSpecFor(item)
    val safeQuantity = availableBaseQuantity.coerceAtLeast(0.0)
    val convertsToPacks = spec.kind == PackagingKind.FLOUR_SUGAR ||
        spec.kind == PackagingKind.SALT ||
        spec.kind == PackagingKind.OIL ||
        spec.kind == PackagingKind.CRATE
    return if (convertsToPacks && spec.unitsPerPack > 0.0) {
        safeQuantity / spec.unitsPerPack
    } else {
        safeQuantity
    }
}

/**
 * Whole physical count shown to the user. Storage stays in the item's base
 * unit for historical compatibility, but every stock or availability display
 * is a clean integer count of bags, Gallons, Crate or pcs.
 */
fun stockDisplayWholeQuantity(item: Item, availableBaseQuantity: Double): Long =
    round(stockDisplayQuantity(item, availableBaseQuantity)).toLong()

/** Bracket-free "<whole count> <physical unit>" balance shared by every display. */
fun stockBalanceText(item: Item, availableBaseQuantity: Double): String =
    "${stockDisplayWholeQuantity(item, availableBaseQuantity)} ${stockUnitLabel(item)}"

/** Signed whole physical movement for the append-only ledger. */
fun signedStockQuantityText(item: Item, quantityChange: Double): String {
    val spec = packagingSpecFor(item)
    val convertsToPacks = spec.kind == PackagingKind.FLOUR_SUGAR ||
        spec.kind == PackagingKind.SALT ||
        spec.kind == PackagingKind.OIL ||
        spec.kind == PackagingKind.CRATE
    val physical = if (convertsToPacks && spec.unitsPerPack > 0.0) {
        quantityChange / spec.unitsPerPack
    } else {
        quantityChange
    }
    val whole = round(physical).toLong()
    val prefix = if (whole > 0) "+$whole" else whole.toString()
    return "$prefix ${stockUnitLabel(item)}"
}

/** Live available-stock text used beside raw-material picker entries. */
fun availableStockText(item: Item, availableBaseQuantity: Double): String =
    "Available: ${stockBalanceText(item, availableBaseQuantity)}"

/** Picker label: `RAW-FLOUR - Flour - Available: 460 bags` (no parentheses). */
fun itemPickerLabel(item: Item, availableBaseQuantity: Double): String =
    "${item.code} - ${item.name} - Available: ${stockBalanceText(item, availableBaseQuantity)}"

/** Picker label for finished goods; generic items pass through unchanged. */
fun finishedGoodPickerLabel(item: Item, availableBaseQuantity: Double): String =
    "${item.code} - ${item.name} - Available: ${stockBalanceText(item, availableBaseQuantity)}"

/** Item label without a base unit such as kg. */
fun stockItemLabel(item: Item): String =
    "${item.code} - ${item.name} - ${stockUnitLabel(item)}"

/** Compact item label without a base unit such as kg. */
fun stockItemName(item: Item): String =
    "${item.name} - ${stockUnitLabel(item)}"

fun formatPackSize(value: Double): String = formatQuantity(value)

/** Integer-only count used by production totals and other stock summaries. */
fun formatWholeQuantity(value: Double): String = round(value).toLong().toString()

/** Whole-number display with thousand separators, e.g. 50,824. */
fun formatWholeQuantityGrouped(value: Double): String =
    String.format(java.util.Locale.US, "%,d", round(value).toLong())

fun formatQuantity(value: Double): String {
    val rounded = round(value * 1000.0) / 1000.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}

fun formatMoney(value: Double): String {
    val rounded = round(value * 100.0) / 100.0
    return String.format(java.util.Locale.US, "%,.2f", rounded)
}

/** Strict sales-order filter: finished products only, never raw materials. */
fun Item.isSellableFinishedProduct(): Boolean =
    kind == "finished_product" || code.trim().uppercase().startsWith("FG-")

/** Strict inter-factory-transfer filter: raw materials only, never finished goods. */
fun Item.isTransferableRawMaterial(): Boolean =
    kind == "raw_material" || code.trim().uppercase().startsWith("RAW-")
