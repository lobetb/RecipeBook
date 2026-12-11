package com.blobet.recipebook.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.blobet.recipebook.R
import com.blobet.recipebook.domain.model.IngredientConversion
import com.blobet.recipebook.domain.model.UnitSystem
import com.blobet.recipebook.domain.model.Ingredient

@Composable
fun IngredientList(
    ingredients: List<Ingredient>,
    originalServings: Int,
    currentServings: Int,
    unitSystem: UnitSystem = UnitSystem.ORIGINAL,
    textScale: Float = 1f,
    addedIngredientKeys: Set<String> = emptySet(),
    onAddIngredient: ((Ingredient) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ingredients.forEach { ingredient ->
            val scaled = ingredient.scaled(originalServings, currentServings)
            val ingredientKey = "${ingredient.orderIndex}:${ingredient.name.lowercase()}"
            IngredientRow(
                ingredient = scaled,
                unitSystem = unitSystem,
                textScale = textScale,
                isAdded = ingredientKey in addedIngredientKeys,
                onAdd = if (onAddIngredient != null) ({ onAddIngredient(scaled) }) else null,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
private fun IngredientRow(
    ingredient: Ingredient,
    unitSystem: UnitSystem,
    textScale: Float,
    isAdded: Boolean,
    onAdd: (() -> Unit)?,
) {
    val baseBody = MaterialTheme.typography.bodyMedium
    val scaledBody: TextStyle = baseBody.copy(fontSize = baseBody.fontSize * textScale)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        val display = IngredientConversion.toDisplay(ingredient, unitSystem)
        val qtyText = display.quantityText
        val unitText = display.unitText

        if (qtyText.isNotBlank()) {
            Text(
                text = "$qtyText ",
                style = scaledBody,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (unitText.isNotBlank()) {
            Text(
                text = "$unitText ",
                style = scaledBody,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = IngredientConversion.convertTemperatureText(display.nameText, unitSystem),
            style = scaledBody,
        )

        if (onAdd != null) {
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
            val buttonModifier = Modifier
                .size(40.dp)
                .background(
                    color = if (isAdded) MaterialTheme.colorScheme.primary else Color.Transparent,
                    shape = CircleShape,
                )
            IconButton(
                onClick = onAdd,
                modifier = buttonModifier,
            ) {
                Icon(
                    imageVector = Icons.Default.AddShoppingCart,
                    contentDescription = stringResource(R.string.add_to_shopping_list),
                    tint = if (isAdded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
