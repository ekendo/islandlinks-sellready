package com.yournerds.sellready

import android.content.res.Configuration
import android.os.Bundle
import android.content.Context
import com.yournerds.sellready.i18n.SellReadyPreferences
import androidx.lifecycle.ViewModelProvider
import com.yournerds.sellready.database.RoomCatalogRepository
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yournerds.sellready.i18n.R as I18nR

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(SellReadyPreferences.localizedContext(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val catalog = ViewModelProvider(this, CatalogViewModel.factory {
            RoomCatalogRepository.open(applicationContext)
        })[CatalogViewModel::class.java]
        val prefs = SellReadyPreferences(applicationContext)
        setContent {
            val rtl = androidx.compose.ui.platform.LocalConfiguration.current.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) { SellReadyTheme { SellReadyHome(catalog, prefs, ::recreate) } }
        }
    }
}

internal fun sellReadyColorScheme(dark: Boolean) =
    if (dark) {
        darkColorScheme(primary = Color(0xFFA8D5C2), background = Color(0xFF121A17))
    } else {
        lightColorScheme(primary = Color(0xFF235947), background = Color(0xFFF3F8F4))
    }

@Composable
private fun SellReadyTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = sellReadyColorScheme(dark), content = content)
}

@Composable
private fun LaunchScreen() {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(I18nR.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(I18nR.string.launch_description),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun LaunchScreenPreview() {
    SellReadyTheme { LaunchScreen() }
}
