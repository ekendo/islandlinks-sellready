package com.yournerds.sellready

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.PricingInputs
import com.yournerds.sellready.domain.estimate
import com.yournerds.sellready.i18n.R
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale

@Composable
fun CatalogScreen(model: CatalogViewModel, defaultCurrency: CurrencyUnit, openSettings: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val current = model.editor
    var salesItem by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    salesItem?.let { id ->
        SalesScreen(model, id) { salesItem = null }
        return
    }
    var transfers by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (transfers) {
        TransferScreen(model.portability) { transfers = false }
        return
    }
    model.listing?.let {
        ListingScreen(model, it)
        return
    }
    Scaffold { padding ->
        val body = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)
        if (current == null) {
            LazyColumn(modifier = body, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(
                        stringResource(R.string.catalog_title),
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { model.add(defaultCurrency) }) { Text(stringResource(R.string.add_item)) }
                        TextButton(onClick = openSettings) { Text(stringResource(R.string.open_settings)) }
                    }
                    TextButton(onClick = { transfers = true }) { Text(stringResource(R.string.transfer)) }
                    TextButton(onClick = { salesItem = "" }) { Text(stringResource(R.string.sales_history)) }
                }
                when {
                    model.loading -> item { CircularProgressIndicator() }
                    model.loadError -> item {
                        Text(stringResource(R.string.catalog_load_error))
                        TextButton(onClick = model::retry) { Text(stringResource(R.string.retry_catalog)) }
                    }
                    model.items.isEmpty() -> item { Text(stringResource(R.string.empty_catalog)) }
                    else -> items(model.items, key = { it.item.id }) { record ->
                        Card(onClick = { model.edit(record) }, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(record.item.name, style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { model.startListing(record) }) { Text(stringResource(R.string.drafts)) }
                                TextButton(onClick = { salesItem = record.item.id }) { Text(stringResource(R.string.item_sales)) }
                                Text(stringResource(R.string.catalog_item_summary, isolate(record.item.sku), record.quantity))
                                record.item.pricing.targetMinor?.let {
                                    Text(stringResource(R.string.target_summary, money(it, record.item.pricing.currency, locale)))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            ItemEditor(model, current, locale, body)
        }
    }
}

@Composable
private fun ItemEditor(model: CatalogViewModel, state: EditorState, locale: Locale, modifier: Modifier) {
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    var discard by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }
    var pendingCurrency by remember { mutableStateOf<CurrencyUnit?>(null) }
    val leave: () -> Unit = {
        if (!model.working) {
            if (state.dirty) discard = true else model.close()
        }
    }
    BackHandler(onBack = leave)

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(if (state.revision == null) R.string.add_item else R.string.edit_item),
            style = MaterialTheme.typography.headlineLarge,
        )
        listOf(
            EditorField.SKU to R.string.item_sku,
            EditorField.BARCODE to R.string.barcode,
            EditorField.NAME to R.string.item_name,
            EditorField.CONDITION to R.string.item_condition,
            EditorField.SPECIFICATIONS to R.string.specifications,
            EditorField.NOTES to R.string.item_notes,
            EditorField.QUANTITY to R.string.item_quantity,
        ).forEach { (field, label) ->
            val keyboard = if (field == EditorField.QUANTITY) KeyboardType.Number else KeyboardType.Text
            EditorText(model, state, field, label, keyboard)
        }

        MediaEditor(model, state)
        Text(stringResource(R.string.pricing_heading), style = MaterialTheme.typography.titleLarge)
        CurrencyPicker(state.currency, !model.working, locale) { selected ->
            if (selected != state.currency) {
                if (monetaryFields.any { state[it].isNotBlank() }) pendingCurrency = selected
                else model.currency(selected)
            }
        }
        Text(stringResource(R.string.currency_hint))
        listOf(
            EditorField.ACQUISITION to R.string.cost_per_unit,
            EditorField.TARGET to R.string.target_price,
            EditorField.FEE_RATE to R.string.fee_rate,
            EditorField.FIXED_FEE to R.string.fixed_fee,
            EditorField.BUYER_SHIPPING to R.string.buyer_shipping,
            EditorField.SHIPPING_COST to R.string.seller_shipping,
            EditorField.OTHER_COST to R.string.other_cost,
        ).forEach { (field, label) -> EditorText(model, state, field, label, KeyboardType.Decimal) }

        EstimateSummary(state.pricingPreview(separator), locale)
        state.error?.let {
            Text(stringResource(errorResource(it)), color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { model.save(separator) }, enabled = !model.working) {
                Text(stringResource(R.string.save_item))
            }
            TextButton(onClick = leave, enabled = !model.working) {
                Text(stringResource(R.string.back_to_catalog))
            }
        }
        if (state.revision != null) {
            TextButton(onClick = { confirmArchive = true }, enabled = !model.working) {
                Text(stringResource(R.string.archive_item))
            }
        }
        if (model.working) CircularProgressIndicator()
    }

    pendingCurrency?.let { selected ->
        AlertDialog(
            onDismissRequest = { pendingCurrency = null },
            title = { Text(stringResource(R.string.change_currency_title)) },
            text = { Text(stringResource(R.string.change_currency_clear, selected.code)) },
            confirmButton = {
                TextButton(onClick = { pendingCurrency = null; model.currency(selected) }) {
                    Text(stringResource(R.string.change_currency_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCurrency = null }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = {
                TextButton(onClick = { discard = false; model.close() }) {
                    Text(stringResource(R.string.discard_changes))
                }
            },
            dismissButton = {
                TextButton(onClick = { discard = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text(stringResource(R.string.archive_item)) },
            text = { Text(stringResource(R.string.archive_explanation)) },
            confirmButton = {
                TextButton(onClick = { confirmArchive = false; model.archive() }) {
                    Text(stringResource(R.string.archive_item))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
}

@Composable
private fun EditorText(
    model: CatalogViewModel,
    state: EditorState,
    field: EditorField,
    label: Int,
    keyboard: KeyboardType,
) {
    OutlinedTextField(
        value = state[field],
        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
            textDirection = if (field == EditorField.SKU || field == EditorField.BARCODE || keyboard != KeyboardType.Text)
                androidx.compose.ui.text.style.TextDirection.Ltr else androidx.compose.ui.text.style.TextDirection.Content),
        onValueChange = { model.change(field, it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        singleLine = field != EditorField.NOTES && field != EditorField.SPECIFICATIONS,
        enabled = !model.working,
        isError = state.invalid == field,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun EstimateSummary(pricing: PricingInputs?, locale: Locale) {
    val result = pricing?.let(::estimate)
    val unknown = stringResource(R.string.estimate_unknown)
    val proceeds = if (pricing != null && result != null) money(result.proceedsMinor, pricing.currency, locale) else unknown
    val profitMinor = result?.profitMinor
    val profit = if (pricing != null && profitMinor != null) money(profitMinor, pricing.currency, locale) else unknown
    Text(stringResource(R.string.estimated_proceeds, proceeds))
    Text(stringResource(R.string.estimated_profit, profit))
}

internal fun money(minor: Long, unit: CurrencyUnit, locale: Locale): String =
    isolate(unit.code + " " + NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = unit.decimals
        maximumFractionDigits = unit.decimals
    }.format(BigDecimal.valueOf(minor, unit.decimals)))

private fun errorResource(error: EditorError) = when (error) {
    EditorError.REQUIRED -> R.string.error_required
    EditorError.NUMBER -> R.string.error_number
    EditorError.DUPLICATE -> R.string.error_duplicate
    EditorError.STALE -> R.string.error_stale
    EditorError.INVALID -> R.string.error_invalid
    EditorError.STORAGE -> R.string.error_storage
}
