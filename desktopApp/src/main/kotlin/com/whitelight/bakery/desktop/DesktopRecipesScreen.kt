package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.RecipeIngredientInput
import com.whitelight.bakery.shared.formatQuantity
import com.whitelight.bakery.shared.isTransferableRawMaterial
import com.whitelight.bakery.shared.itemPickerLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemLabel
import com.whitelight.bakery.shared.stockUnitLabel

private data class DesktopIngredientDraft(
    val itemId: String? = null,
    val quantity: String = "",
    val isOptional: Boolean = false,
)

/** Recipes belong to any factory in the dynamic factories table. */
@Composable
fun DesktopRecipesScreen(state: DesktopAppState) {
    var formFactoryId by remember { mutableStateOf<String?>(null) }
    var description by remember { mutableStateOf("") }
    var outputItemId by remember { mutableStateOf<String?>(null) }
    var outputQuantity by remember { mutableStateOf("") }
    val drafts = remember { mutableStateListOf(DesktopIngredientDraft()) }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    var editingRecipeId by remember { mutableStateOf<String?>(null) }

    fun itemLabel(id: String?): String =
        state.items.firstOrNull { it.id == id }?.name ?: "Select item"

    fun item(id: String?): com.whitelight.bakery.shared.Item? =
        state.items.firstOrNull { it.id == id }

    fun itemUnit(id: String?): String =
        item(id)?.let { stockUnitLabel(it) } ?: "unit"

    fun factoryLabel(id: String): String =
        state.factories.firstOrNull { it.id == id }?.code ?: id.take(8)

    val targetFactoryId = formFactoryId ?: state.selectedFactoryId
    val visibleRecipes = if (state.selectedFactoryId == null) {
        state.recipes
    } else {
        state.recipes.filter { it.factoryId == state.selectedFactoryId }
    }
    val finishedGoods = state.items.filter { it.isActive && it.kind == "finished_product" }
    val rawMaterials = state.items.filter { it.isActive && it.isTransferableRawMaterial() }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Recipes (${visibleRecipes.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopPickerMenu(
                            "Factory",
                            state.factories.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" },
                            formFactoryId,
                        ) { formFactoryId = it }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        DesktopPickerMenu(
                            "Output product",
                            finishedGoods.map { it.id to stockItemLabel(it) },
                            outputItemId,
                        ) { outputItemId = it }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = outputQuantity, onValueChange = { outputQuantity = it }, label = { Text("Standard output per batch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Ingredients", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                Text(
                    "Live available stock is shown beside each raw material.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopMuted,
                )
                drafts.forEachIndexed { index, draft ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            DesktopPickerMenu(
                                "Ingredient ${index + 1}",
                                rawMaterials.map { item ->
                                    item.id to itemPickerLabel(item, state.availableStock(item.id, targetFactoryId))
                                },
                                draft.itemId,
                            ) { drafts[index] = draft.copy(itemId = it) }
                        }
                        OutlinedTextField(
                            value = draft.quantity,
                            onValueChange = { drafts[index] = draft.copy(quantity = it) },
                            label = { Text("Quantity per batch in ${itemUnit(draft.itemId)}") },
                            singleLine = true,
                        )
                        Checkbox(
                            checked = draft.isOptional,
                            onCheckedChange = { drafts[index] = draft.copy(isOptional = it) },
                        )
                        Text("Optional", color = DesktopPrimary)
                        TextButton(onClick = { if (drafts.size > 1) drafts.removeAt(index) }) { Text("Remove") }
                    }
                }
                TextButton(onClick = { drafts.add(DesktopIngredientDraft()) }) { Text("+ Add ingredient") }
                DesktopErrorCard(
                    formError,
                    onDismiss = { formError = null },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Button(onClick = {
                    val quantity = outputQuantity.toDoubleOrNull()
                    val lines = drafts.mapNotNull { draft ->
                        val qty = draft.quantity.toDoubleOrNull()
                        val draftItem = state.items.firstOrNull { it.id == draft.itemId }
                        if (draft.itemId == null || qty == null || qty <= 0) null
                        else RecipeIngredientInput(
                            itemId = draft.itemId!!,
                            quantity = draftItem
                                ?.let { packagingBaseQuantity(packagingSpecFor(it), qty) }
                                ?: qty,
                            isOptional = draft.isOptional,
                        )
                    }
                    if (targetFactoryId == null ||
                        outputItemId == null || quantity == null || quantity <= 0 || lines.isEmpty()
                    ) {
                        formError = "Choose a factory, output product and at least one valid ingredient."
                    } else {
                        val outputItem = state.items.firstOrNull { it.id == outputItemId }
                        state.createRecipe(
                            targetFactoryId, desktopRecipeCode(outputItem?.code), desktopRecipeName(outputItem?.name),
                            description.takeIf { it.isNotBlank() }, outputItemId!!, quantity, lines,
                        ) { error ->
                            formError = error
                            if (error == null) {
                                description = ""; outputQuantity = ""
                                drafts.clear(); drafts.add(DesktopIngredientDraft())
                                actionSuccess = "Recipe saved successfully."
                            }
                        }
                    }
                }, enabled = !state.isSaving) { Text(if (state.isSaving) "Saving..." else "Save recipe") }
            }
        }

        Spacer(Modifier.height(12.dp))
        DesktopSuccessCard(actionSuccess, onDismiss = { actionSuccess = null })
        DesktopErrorCard(actionError, onDismiss = { actionError = null })
            }
        }
        items(visibleRecipes, key = { it.id }) { recipe ->
                val ingredients = state.recipeIngredients.filter { it.recipeId == recipe.id }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "${recipe.code} - ${recipe.name}" +
                                if (state.selectedFactoryId == null) " [${factoryLabel(recipe.factoryId)}]" else "",
                            style = MaterialTheme.typography.titleMedium,
                            color = DesktopPrimary,
                        )
                        Text(
                            "Output: ${itemLabel(recipe.outputItemId)} x " +
                                (item(recipe.outputItemId)?.let {
                                    stockBalanceText(it, recipe.outputQuantity)
                                } ?: formatQuantity(recipe.outputQuantity)) +
                                " | ${if (recipe.isActive) "Active" else "Inactive"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                        ingredients.forEach { ingredient ->
                            Text(
                                "- ${itemLabel(ingredient.itemId)}: " +
                                    (item(ingredient.itemId)?.let {
                                        stockBalanceText(it, ingredient.quantity)
                                    } ?: formatQuantity(ingredient.quantity)) +
                                    if (ingredient.isOptional) " (optional)" else " (required)",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        Row {
                            TextButton(
                                onClick = {
                                    state.setRecipeActive(recipe.id, !recipe.isActive) { error ->
                                        actionError = error
                                        if (error == null) {
                                            actionSuccess = "Recipe ${recipe.code} " +
                                                (if (recipe.isActive) "deactivated." else "activated.")
                                        }
                                    }
                                },
                                enabled = !state.isSaving,
                            ) { Text(if (recipe.isActive) "Deactivate" else "Activate") }
                            if (state.canEditRecord("recipe")) {
                                TextButton(
                                    onClick = {
                                        editingRecipeId =
                                            if (editingRecipeId == recipe.id) null else recipe.id
                                    },
                                ) {
                                    Text(if (editingRecipeId == recipe.id) "Close edit" else "Edit recipe")
                                }
                            }
                        }
                        if (editingRecipeId == recipe.id) {
                            Spacer(Modifier.height(8.dp))
                            DesktopRecipeEditForm(
                                state = state,
                                recipe = recipe,
                                onSaved = {
                                    editingRecipeId = null
                                    actionSuccess = "Recipe ${recipe.code} updated; records were refreshed."
                                },
                                onCancel = { editingRecipeId = null },
                            )
                        }
                    }
                }
            }
        }
}

/**
 * Desktop recipe editor. Quantities are entered in the physical packaging units
 * used by the create form and converted back to base units before the RPC.
 */
@Composable
private fun DesktopRecipeEditForm(
    state: DesktopAppState,
    recipe: com.whitelight.bakery.shared.Recipe,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val finishedGoods = state.items.filter { it.isActive && it.kind == "finished_product" }
    val rawMaterials = state.items.filter { it.isActive && it.isTransferableRawMaterial() }
    var description by remember(recipe.id) { mutableStateOf(recipe.description ?: "") }
    var outputItemId by remember(recipe.id) { mutableStateOf<String?>(recipe.outputItemId) }
    var outputQuantity by remember(recipe.id) {
        mutableStateOf(formatQuantity(recipe.outputQuantity))
    }
    val existing = state.recipeIngredients.filter { it.recipeId == recipe.id }
    val drafts = remember(recipe.id) {
        mutableStateListOf<DesktopIngredientDraft>().apply {
            if (existing.isEmpty()) {
                add(DesktopIngredientDraft())
            } else {
                existing.sortedBy { it.sortOrder }.forEach { ingredient ->
                    val item = state.items.firstOrNull { it.id == ingredient.itemId }
                    val displayQuantity = item?.let {
                        val units = packagingSpecFor(it).unitsPerPack
                        if (units > 0.0) ingredient.quantity / units else ingredient.quantity
                    } ?: ingredient.quantity
                    add(
                        DesktopIngredientDraft(
                            itemId = ingredient.itemId,
                            quantity = formatQuantity(displayQuantity),
                            isOptional = ingredient.isOptional,
                        ),
                    )
                }
            }
        }
    }
    var formError by remember(recipe.id) { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Edit recipe ${recipe.code}",
            style = MaterialTheme.typography.titleMedium,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        DesktopPickerMenu(
            "Output product",
            finishedGoods.map { it.id to stockItemLabel(it) },
            outputItemId,
        ) { outputItemId = it }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = outputQuantity,
            onValueChange = { outputQuantity = it },
            label = { Text("Standard output per batch") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text("Ingredients", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        drafts.forEachIndexed { index, draft ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu(
                        "Ingredient ${index + 1}",
                        rawMaterials.map { item ->
                            item.id to itemPickerLabel(
                                item,
                                state.availableStock(item.id, recipe.factoryId),
                            )
                        },
                        draft.itemId,
                    ) { drafts[index] = draft.copy(itemId = it) }
                }
                OutlinedTextField(
                    value = draft.quantity,
                    onValueChange = { drafts[index] = draft.copy(quantity = it) },
                    label = { Text("Quantity per batch") },
                    singleLine = true,
                )
                Checkbox(
                    checked = draft.isOptional,
                    onCheckedChange = { drafts[index] = draft.copy(isOptional = it) },
                )
                Text("Optional", color = DesktopPrimary)
                TextButton(onClick = { if (drafts.size > 1) drafts.removeAt(index) }) {
                    Text("Remove")
                }
            }
        }
        TextButton(onClick = { drafts.add(DesktopIngredientDraft()) }) { Text("+ Add ingredient") }
        DesktopErrorCard(formError, onDismiss = { formError = null })
        Button(
            onClick = {
                val quantity = outputQuantity.toDoubleOrNull()
                val lines = drafts.mapNotNull { draft ->
                    val qty = draft.quantity.toDoubleOrNull()
                    val draftItem = state.items.firstOrNull { it.id == draft.itemId }
                    if (draft.itemId == null || qty == null || qty <= 0) null
                    else RecipeIngredientInput(
                        itemId = draft.itemId!!,
                        quantity = draftItem
                            ?.let { packagingBaseQuantity(packagingSpecFor(it), qty) }
                            ?: qty,
                        isOptional = draft.isOptional,
                    )
                }
                if (outputItemId == null || quantity == null || quantity <= 0 || lines.isEmpty()) {
                    formError = "Choose an output product and at least one valid ingredient."
                } else {
                    state.updateRecipe(
                        recipeId = recipe.id,
                        description = description.takeIf { it.isNotBlank() },
                        outputItemId = outputItemId!!,
                        outputQuantity = quantity,
                        ingredients = lines,
                    ) { error ->
                        formError = error
                        if (error == null) {
                            onSaved()
                        }
                    }
                }
            },
            enabled = !state.isSaving,
        ) { Text(if (state.isSaving) "Saving..." else "Update recipe") }
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

private fun desktopRecipeCode(outputCode: String?): String {
    val stamp = java.text.SimpleDateFormat("yyyyMMddHHmmssSSS", java.util.Locale.US)
        .format(java.util.Date())
    val base = outputCode?.trim()?.takeIf { it.isNotBlank() } ?: "GEN"
    return "RCP-$base-$stamp"
}

private fun desktopRecipeName(outputName: String?): String =
    (outputName?.trim()?.takeIf { it.isNotBlank() } ?: "Recipe") + " recipe"
