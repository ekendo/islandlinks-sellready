package com.yournerds.sellready

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yournerds.sellready.database.*
import com.yournerds.sellready.domain.CatalogRecord
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.i18n.R
import java.math.BigDecimal
import java.math.BigInteger
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun actionLabel(kind: SaleKind) = when (kind) {
    SaleKind.SALE -> R.string.sale
    SaleKind.REFUND -> R.string.refund
    SaleKind.RETURN -> R.string.stock_return
    SaleKind.CORRECTION -> R.string.sale_correction
}

private fun total(value: BigInteger, unit: CurrencyUnit, locale: Locale) =
    isolate(unit.code + " " + NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = unit.decimals
        maximumFractionDigits = unit.decimals
    }.format(BigDecimal(value, unit.decimals)))

@Composable
private fun ActualTotals(unit: CurrencyUnit, net: BigInteger, profit: BigInteger?) {
    val locale = LocalConfiguration.current.locales[0]
    Text(stringResource(R.string.actual_net, total(net, unit, locale)), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.actual_profit, profit?.let { total(it, unit, locale) } ?: stringResource(R.string.estimate_unknown)))
}

@Composable
internal fun SalesScreen(model: CatalogViewModel, itemId: String, back: () -> Unit) {
    val all by model.sales.history.collectAsState(initial = null)
    val record = model.items.find { it.item.id == itemId }
    val rows = remember(all, itemId) { all.orEmpty().filter { itemId.isEmpty() || it.event.itemId == itemId } }
    val latest = remember(rows) { rows.distinctBy { it.event.saleId }.map { it.event.id }.toSet() }
    var action by rememberSaveable { mutableStateOf<SaleKind?>(null) }
    var eventId by rememberSaveable { mutableStateOf<String?>(null) }
    val previous = rows.find { it.event.id == eventId }
    val kind = action
    BackHandler(onBack = back)
    if (kind != null && all != null && (previous != null || kind == SaleKind.SALE && record != null)) {
        key(kind, eventId) {
            SaleForm(model.sales, record, previous, kind) { action = null }
        }
        return
    }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                TextButton(onClick = back) { Text(stringResource(R.string.back_to_catalog)) }
                Text(stringResource(R.string.sales_history), style = MaterialTheme.typography.headlineSmall)
                if (record != null) {
                    Text(record.item.name, style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.catalog_item_summary, isolate(record.item.sku), record.quantity))
                    Button(onClick = { eventId = null; action = SaleKind.SALE }, enabled = record.quantity > 0) {
                        Text(stringResource(R.string.record_sale))
                    }
                    for (summary in remember(rows) { summarizeSales(rows.map { it.event }) }) {
                        Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text(stringResource(R.string.units_sold, summary.units))
                                ActualTotals(CurrencyUnit.valueOf(summary.currency), summary.net, summary.profit)
                            }
                        }
                    }
                }
                if (all == null) CircularProgressIndicator()
                else if (rows.isEmpty()) Text(stringResource(R.string.actual_not_recorded))
                else Text(stringResource(R.string.history_hint))
            }
            items(rows, key = { it.event.id }) { row ->
                val sale = row.event
                val unit = CurrencyUnit.valueOf(sale.currency)
                val locale = LocalConfiguration.current.locales[0]
                val current = sale.id in latest
                val terms = sale.settlement
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.itemName + " · " + isolate(row.sku), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(actionLabel(SaleKind.valueOf(sale.kind))) + " · " +
                            stringResource(if (current) R.string.sale_current else R.string.sale_prior))
                        Text(sale.marketplace + " · " + isolate(sale.reference))
                        Text(stringResource(R.string.sale_date) + " · " + isolate(sale.saleDate))
                        val time = java.text.DateFormat.getDateTimeInstance(
                            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, locale,
                        ).format(java.util.Date(sale.recordedAt))
                        Text(stringResource(R.string.recorded_time) + " · " + time)
                        Text(stringResource(R.string.sale_quantity) + " · " + sale.quantity)
                        Text(stringResource(R.string.returned_total) + " · " + sale.returned)
                        for ((label, amount) in listOf(
                            R.string.sale_gross to sale.grossMinor, R.string.sale_fee to sale.feeMinor,
                            R.string.sale_shipping to sale.shippingMinor, R.string.refunded_total to sale.refundedMinor,
                        )) Text(stringResource(label) + " · " + money(amount, unit, locale))
                        ActualTotals(unit, terms.net.toBigInteger(), terms.profit(sale.unitCostMinor))
                        if (sale.reason.isNotBlank()) Text(sale.reason)
                        if (current) {
                            for (option in listOf(SaleKind.REFUND, SaleKind.RETURN, SaleKind.CORRECTION)) {
                                val enabled = when (option) {
                                    SaleKind.REFUND -> terms.refundedMinor < terms.grossMinor
                                    SaleKind.RETURN -> terms.sold > 0
                                    else -> true
                                }
                                TextButton(enabled = enabled, onClick = { eventId = sale.id; action = option }) {
                                    Text(stringResource(actionLabel(option)))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun decimal(value: Long, unit: CurrencyUnit) = BigDecimal.valueOf(value, unit.decimals).toPlainString()

internal fun saleMinor(raw: String, unit: CurrencyUnit, separator: Char): Long {
    val text = raw.trim().asciiDigits().replace(separator, '.')
    require(text.length <= 24 && text.matches(Regex("[0-9]+([.][0-9]+)?")))
    require(text.substringAfter('.', "").length <= unit.decimals)
    return BigDecimal(text).movePointRight(unit.decimals).longValueExact()
}

@Composable
private fun SaleForm(sales: Sales, record: CatalogRecord?, row: SaleRow?, kind: SaleKind, close: () -> Unit) {
    val previous = row?.event
    val old = previous?.settlement
    val locale = LocalConfiguration.current.locales[0]
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    var code by rememberSaveable { mutableStateOf(previous?.currency ?: requireNotNull(record).item.pricing.currency.code) }
    val unit = CurrencyUnit.valueOf(code)
    var marketplace by rememberSaveable { mutableStateOf(previous?.marketplace.orEmpty()) }
    var reference by rememberSaveable { mutableStateOf(previous?.reference.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(old?.saleDate ?: LocalDate.now().toString()) }
    var quantity by rememberSaveable { mutableStateOf(old?.quantity?.toString() ?: "1") }
    var gross by rememberSaveable { mutableStateOf(old?.let { decimal(it.grossMinor, unit) }.orEmpty()) }
    var fees by rememberSaveable { mutableStateOf(decimal(old?.feeMinor ?: 0, unit)) }
    var shipping by rememberSaveable { mutableStateOf(decimal(old?.shippingMinor ?: 0, unit)) }
    var returned by rememberSaveable { mutableStateOf(old?.returned?.toString() ?: "0") }
    var refunded by rememberSaveable { mutableStateOf(decimal(old?.refundedMinor ?: 0, unit)) }
    var change by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val terms = runCatching {
        when (kind) {
            SaleKind.REFUND -> requireNotNull(old).let {
                val amount = saleMinor(change, unit, separator)
                require(amount > 0)
                it.copy(refundedMinor = Math.addExact(it.refundedMinor, amount))
            }
            SaleKind.RETURN -> requireNotNull(old).let {
                val count = change.toInt()
                require(count > 0)
                it.copy(returned = Math.addExact(it.returned, count))
            }
            else -> Settlement(date.asciiDigits(), quantity.toInt(), saleMinor(gross, unit, separator),
                saleMinor(fees, unit, separator), saleMinor(shipping, unit, separator),
                returned.toInt(), saleMinor(refunded, unit, separator))
        }.also { it.validate() }
    }.getOrNull()
    val cost = if (previous != null) previous.unitCostMinor else
        record?.item?.pricing?.takeIf { it.currency == unit }?.acquisitionMinor
    BackHandler { if (!busy) close() }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(actionLabel(kind)), style = MaterialTheme.typography.headlineSmall)
            Text(row?.itemName ?: requireNotNull(record).item.name, style = MaterialTheme.typography.titleMedium)
            if (previous == null) {
                SaleField(R.string.marketplace, marketplace, busy) { marketplace = it }
                SaleField(R.string.sale_reference, reference, busy) { reference = it }
                Text(stringResource(R.string.reference_hint))
                CurrencyPicker(unit, !busy, locale) {
                    if (it != unit) {
                        code = it.code
                        gross = ""
                        fees = "0"
                        shipping = "0"
                        refunded = "0"
                    }
                }
                Text(stringResource(R.string.currency_hint))
            } else Text("$marketplace · ${isolate(reference)} · $code")
            when (kind) {
                SaleKind.REFUND -> {
                    Text(stringResource(R.string.refund_hint))
                    SaleField(R.string.refund_amount, change, busy, KeyboardType.Decimal) { change = it }
                }
                SaleKind.RETURN -> {
                    Text(stringResource(R.string.return_hint))
                    SaleField(R.string.return_units, change, busy, KeyboardType.Number) { change = it }
                }
                else -> {
                    Text(stringResource(R.string.amount_hint))
                    SaleField(R.string.sale_date, date, busy) { date = it }
                    SaleField(R.string.sale_quantity, quantity, busy, KeyboardType.Number) { quantity = it }
                    SaleField(R.string.sale_gross, gross, busy, KeyboardType.Decimal) { gross = it }
                    SaleField(R.string.sale_fee, fees, busy, KeyboardType.Decimal) { fees = it }
                    SaleField(R.string.sale_shipping, shipping, busy, KeyboardType.Decimal) { shipping = it }
                    if (previous != null) {
                        SaleField(R.string.returned_total, returned, busy, KeyboardType.Number) { returned = it }
                        SaleField(R.string.refunded_total, refunded, busy, KeyboardType.Decimal) { refunded = it }
                    }
                }
            }
            if (previous != null) SaleField(R.string.event_reason, reason, busy) { reason = it }
            if (terms != null) {
                ActualTotals(unit, terms.net.toBigInteger(), terms.profit(cost))
                Text(stringResource(R.string.stock_change, (old?.sold ?: 0) - terms.sold))
                if (cost == null) Text(stringResource(R.string.cost_unknown))
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(enabled = !busy, onClick = {
                if (terms == null || terms == old || marketplace.isBlank() || reference.isBlank() ||
                    previous != null && reason.isBlank()) error = R.string.invalid_sale
                else confirm = true
            }) { Text(stringResource(R.string.save_item)) }
            TextButton(enabled = !busy, onClick = close) { Text(stringResource(R.string.sales_history)) }
        }
    }
    if (confirm && terms != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(actionLabel(kind))) },
            text = {
                Column {
                    Text("$marketplace · ${isolate(reference)}")
                    Text(stringResource(R.string.stock_change, (old?.sold ?: 0) - terms.sold))
                    ActualTotals(unit, terms.net.toBigInteger(), terms.profit(cost))
                    Text(stringResource(R.string.confirm_event))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    busy = true
                    scope.launch {
                        try {
                            if (previous == null) sales.record(requireNotNull(record).item.id, marketplace, reference, code, terms)
                            else sales.revise(previous, kind, terms, reason)
                            close()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SaleRejected) {
                            error = when (e.failure) {
                                SaleFailure.DUPLICATE -> R.string.duplicate_sale
                                SaleFailure.STOCK -> R.string.sale_stock
                                SaleFailure.STALE -> R.string.error_stale
                            }
                        } catch (_: IllegalArgumentException) {
                            error = R.string.invalid_sale
                        } catch (_: Exception) {
                            error = R.string.error_storage
                        } finally { busy = false }
                    }
                }) { Text(stringResource(R.string.save_item)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
}

@Composable
private fun SaleField(label: Int, value: String, busy: Boolean, keyboard: KeyboardType = KeyboardType.Text,
                      update: (String) -> Unit) {
    OutlinedTextField(value, update, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
            textDirection = if (keyboard != KeyboardType.Text || label == R.string.sale_date || label == R.string.sale_reference)
                androidx.compose.ui.text.style.TextDirection.Ltr else androidx.compose.ui.text.style.TextDirection.Content),
        label = { Text(stringResource(label)) }, keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}
