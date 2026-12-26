package com.yournerds.sellready

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.i18n.AppLanguage
import com.yournerds.sellready.i18n.R
import com.yournerds.sellready.i18n.SellReadyPreferences
import java.util.Locale

@Composable
fun SellReadyHome(model: CatalogViewModel, preferences: SellReadyPreferences, recreate: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf(preferences.currencyCode) }
    val currency = CurrencyUnit.find(code) ?: CurrencyUnit.USD
    if (settings) {
        SettingsScreen(
            currency = currency,
            language = preferences.language,
            onCurrency = {
                preferences.currencyCode = it.code
                code = it.code
            },
            onLanguage = {
                if (it != preferences.language) {
                    preferences.language = it
                    recreate()
                }
            },
            back = { settings = false },
        )
    } else {
        CatalogScreen(model, currency, openSettings = { settings = true })
    }
}

@Composable
private fun SettingsScreen(
    currency: CurrencyUnit,
    language: AppLanguage,
    onCurrency: (CurrencyUnit) -> Unit,
    onLanguage: (AppLanguage) -> Unit,
    back: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    BackHandler(onBack = back)
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.open_settings), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.default_currency), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.default_currency_hint))
            CurrencyPicker(currency, enabled = true, locale, onCurrency)
            Text(stringResource(R.string.app_language), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.selectableGroup()) {
                AppLanguage.entries.forEach { option ->
                    SelectionRow(
                        title = option.endonym ?: stringResource(R.string.system_language),
                        selected = option == language,
                        choose = { onLanguage(option) },
                    )
                }
            }
            Text(stringResource(R.string.privacy), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.privacy_body))
            TextButton(onClick = back) { Text(stringResource(R.string.back_to_catalog)) }
        }
    }
}

@Composable
internal fun CurrencyPicker(
    unit: CurrencyUnit,
    enabled: Boolean,
    locale: Locale,
    onSelect: (CurrencyUnit) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = true }, enabled = enabled) {
        Text(stringResource(R.string.currency_value, currencyTitle(unit, locale)))
    }
    if (expanded) {
        var query by rememberSaveable { mutableStateOf("") }
        val results = remember(query, locale) { CurrencyUnit.search(query, locale) }
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(stringResource(R.string.select_currency)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.search_currency)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (results.isEmpty()) Text(stringResource(R.string.no_currency_matches))
                    LazyColumn(Modifier.heightIn(max = 300.dp).selectableGroup()) {
                        items(results, key = { it.code }) { option ->
                            SelectionRow(currencyTitle(option, locale), option == unit) {
                                expanded = false
                                onSelect(option)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expanded = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
}

@Composable
private fun SelectionRow(title: String, selected: Boolean, choose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = choose)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(title)
    }
}

private fun currencyTitle(unit: CurrencyUnit, locale: Locale): String = "${isolate(unit.code)} · ${unit.localizedName(locale)}"
