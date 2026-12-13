package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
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
import com.whitelight.bakery.state.BakeryAppState

private data class IngredientDraft(
    val itemId: String? = null,
    val quantity: String = "",
    val isOptional: Boolean = false,
)

/** Recipes are scoped to whatever factories exist in the factories table. */
@Composable
fun RecipesScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(false) }
    var formFactoryId by remember { mutableStateOf<String?>(null) }
    var description by rememberSaveable { mutableStateOf("") }
    var outputItemId by remember { mutableStateOf<String?>(null) }
    var outputQuantity by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val drafts = remember { mutableStateListOf(IngredientDraft()) }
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

    // Owner may create a recipe in any factory; staff always use their assigned factory.
    val targetFactoryId = if (state.isOwner) {
        formFactoryId ?: state.selectedFactoryId
    } else {
        state.selectedFactoryId
    }
    val visibleRecipes = if (state.selectedFactoryId == null) {
        state.recipes
    } else {
        state.recipes.filter { it.factoryId == state.selectedFactoryId }
    }
    val finishedGoods = state.items.filter { it.isActive && it.kind == "finished_product" }
    val rawMaterials = state.items.filter { it.isActive && it.isTransferableRawMaterial() }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        if (state.canManageProduction) {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide recipe form" else "New recipe")
            }
        }
        if (showForm && state.canManageProduction) {
            Spacer(Modifier.height(8.dp))
            BakeryFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (state.isOwner) {
                        PickerMenu(
                            label = "Factory",
                            options = state.factories.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" },
                            selectedId = formFactoryId,
                            onSelect = { formFactoryId = it },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description (optional)") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Output product",
                        options = finishedGoods.map { it.id to stockItemLabel(it) },
                        selectedId = outputItemId,
                        onSelect = { outputItemId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = outputQuantity,
                        onValueChange = { outputQuantity = it },
                        label = "Standard output per batch",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Ingredients", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Live available stock is shown beside each raw material.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    drafts.forEachIndexed { index, draft ->
                        Spacer(Modifier.height(6.dp))
                        PickerMenu(
                            label = "Ingredient ${index + 1}",
                            options = rawMaterials.map { item ->
                                item.id to itemPickerLabel(item, state.availableStock(item.id, targetFactoryId))
                            },
                            selectedId = draft.itemId,
                            onSelect = { drafts[index] = draft.copy(itemId = it) },
                        )
                        DecimalTextField(
                            value = draft.quantity,
                            onValueChange = { drafts[index] = draft.copy(quantity = it) },
                            label = "Quantity per batch in ${itemUnit(draft.itemId)}",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(
                                checked = draft.isOptional,
                                onCheckedChange = { drafts[index] = draft.copy(isOptional = it) },
                            )
                            Text("Optional ingredient (skipped if stock is short)")
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { if (drafts.size > 1) drafts.removeAt(index) }) {
                                Text("Remove")
                            }
                        }
                    }
                    TextButton(onClick = { drafts.add(IngredientDraft()) }) { Text("+ Add ingredient") }
                    ErrorBanner(formError, onDismiss = { formError = null })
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
                            if (targetFactoryId == null ||
                                outputItemId == null || quantity == null || quantity <= 0 || lines.isEmpty()
                            ) {
                                formError = "Choose a factory, output product and at least one valid ingredient."
                            } else {
                                val outputItem = state.items.firstOrNull { it.id == outputItemId }
                                state.createRecipe(
                                    factoryId = targetFactoryId,
                                    code = generatedRecipeCode(outputItem?.code),
                                    name = recipeName(outputItem?.name),
                                    description = description.takeIf { it.isNotBlank() },
                                    outputItemId = outputItemId!!,
                                    outputQuantity = quantity,
                                    ingredients = lines,
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        showForm = false
                                        description = ""
                                        outputQuantity = ""
                                        drafts.clear()
                                        drafts.add(IngredientDraft())
                                        actionSuccess = "Recipe saved successfully."
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                    ) { Text(if (state.isSaving) "Saving..." else "Save recipe") }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        SuccessBanner(actionSuccess, onDismiss = { actionSuccess = null })
        ErrorBanner(actionError, onDismiss = { actionError = null })
        Text("Recipes (${visibleRecipes.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (visibleRecipes.isEmpty()) {
            item { EmptyState("No recipes yet for this factory.") }
        } else {
            items(visibleRecipes, key = { it.id }) { recipe ->
                    val ingredients = state.recipeIngredients.filter { it.recipeId == recipe.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "${recipe.code} - ${recipe.name}" +
                                    if (state.selectedFactoryId == null) " [${factoryLabel(recipe.factoryId)}]" else "",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "Output: ${itemLabel(recipe.outputItemId)} x " +
                                    (item(recipe.outputItemId)?.let {
                                        stockBalanceText(it, recipe.outputQuantity)
                                    } ?: formatQuantity(recipe.outputQuantity)) +
                                    "  |  ${if (recipe.isActive) "Active" else "Inactive"}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            ingredients.forEach { ingredient ->
                                Text(
                                    text = "- ${itemLabel(ingredient.itemId)}: " +
                                        (item(ingredient.itemId)?.let {
                                            stockBalanceText(it, ingredient.quantity)
                                        } ?: formatQuantity(ingredient.quantity)) +
                                        if (ingredient.isOptional) " (optional)" else " (required)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                if (state.canManageProduction) {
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
                                }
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
                                RecipeEditForm(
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
}

/**
 * Edit a recipe header and its ingredient lines. Quantities are shown in the
 * same physical packaging units as the create form and converted back to base
 * units before the security-definer RPC writes them.
 */
@Composable
private fun RecipeEditForm(
    state: BakeryAppState,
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
        mutableStateListOf<IngredientDraft>().apply {
            if (existing.isEmpty()) {
                add(IngredientDraft())
            } else {
                existing.sortedBy { it.sortOrder }.forEach { ingredient ->
                    val item = state.items.firstOrNull { it.id == ingredient.itemId }
                    val displayQuantity = item?.let {
                        val units = packagingSpecFor(it).unitsPerPack
                        if (units > 0.0) ingredient.quantity / units else ingredient.quantity
                    } ?: ingredient.quantity
                    add(
                        IngredientDraft(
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
        Text("Edit recipe ${recipe.code}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        PickerMenu(
            label = "Output product",
            options = finishedGoods.map { it.id to stockItemLabel(it) },
            selectedId = outputItemId,
            onSelect = { outputItemId = it },
        )
        Spacer(Modifier.height(8.dp))
        DecimalTextField(
            value = outputQuantity,
            onValueChange = { outputQuantity = it },
            label = "Standard output per batch",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text("Ingredients", style = MaterialTheme.typography.titleSmall)
        drafts.forEachIndexed { index, draft ->
            Spacer(Modifier.height(6.dp))
            PickerMenu(
                label = "Ingredient ${index + 1}",
                options = rawMaterials.map { item ->
                    item.id to itemPickerLabel(item, state.availableStock(item.id, recipe.factoryId))
                },
                selectedId = draft.itemId,
                onSelect = { drafts[index] = draft.copy(itemId = it) },
            )
            DecimalTextField(
                value = draft.quantity,
                onValueChange = { drafts[index] = draft.copy(quantity = it) },
                label = "Quantity per batch",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = draft.isOptional,
                    onCheckedChange = { drafts[index] = draft.copy(isOptional = it) },
                )
                Text("Optional ingredient")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { if (drafts.size > 1) drafts.removeAt(index) }) {
                    Text("Remove")
                }
            }
        }
        TextButton(onClick = { drafts.add(IngredientDraft()) }) { Text("+ Add ingredient") }
        Spacer(Modifier.height(8.dp))
        ErrorBanner(formError, onDismiss = { formError = null })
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
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isSaving) "Saving..." else "Update recipe") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel")
        }
    }
}

private fun generatedRecipeCode(outputCode: String?): String {
    val stamp = java.text.SimpleDateFormat("yyyyMMddHHmmssSSS", java.util.Locale.US)
        .format(java.util.Date())
    val base = outputCode?.trim()?.takeIf { it.isNotBlank() } ?: "GEN"
    return "RCP-$base-$stamp"
}

private fun recipeName(outputName: String?): String =
    (outputName?.trim()?.takeIf { it.isNotBlank() } ?: "Recipe") + " recipe"
