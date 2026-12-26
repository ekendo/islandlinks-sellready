package com.yournerds.sellready

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import com.yournerds.sellready.database.PhotoStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yournerds.sellready.domain.CatalogRecord
import com.yournerds.sellready.domain.Channel
import com.yournerds.sellready.i18n.AppLanguage
import com.yournerds.sellready.i18n.R
import kotlinx.coroutines.*

@Composable
internal fun ListingScreen(model: CatalogViewModel, record: CatalogRecord) {
    val item = record.item
    val draft = model.draft
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var replace by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val enabled = !model.working && !sharing
    val leave: () -> Unit = {
        if (enabled) {
            if (draft?.dirty == true) discard = true else model.startListing(null)
        }
    }
    BackHandler(onBack = leave)
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.drafts), style = MaterialTheme.typography.headlineSmall)
            Text(item.name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.draft_hint))
            val languages = AppLanguage.entries.filter { it.tag != null }
            val canSwitch = enabled && draft?.dirty != true
            if (draft == null) {
                Text(stringResource(R.string.listing_language))
                languages.forEach { language ->
                    TextButton(
                        onClick = { model.selectDraft(requireNotNull(language.tag), Channel.COMMON) },
                        enabled = enabled,
                    ) { Text(requireNotNull(language.endonym)) }
                }
            } else {
                val key = draft.key
                val text = draft.text
                val language = languages.single { it.tag == key.locale }
                TextButton(onClick = { model.startListing(record); preview = false }, enabled = canSwitch) {
                    Text(stringResource(R.string.listing_language) + " · " + language.endonym)
                }
                val channels = mapOf(
                    Channel.COMMON to stringResource(R.string.common_draft),
                    Channel.EBAY to "eBay",
                    Channel.CLASSIFIEDS to stringResource(R.string.classifieds),
                )
                if (key.channel == Channel.COMMON && draft.saved == null) {
                    Text(stringResource(R.string.save_base))
                } else {
                    channels.forEach { (channel, label) ->
                        FilterChip(
                            selected = channel == key.channel,
                            onClick = { model.selectDraft(key.locale, channel); preview = false },
                            enabled = canSwitch && channel != key.channel,
                            label = { Text(label) },
                        )
                    }
                }
                if (draft.dirty) Text(stringResource(R.string.unsaved_draft))
                TextButton(onClick = { preview = !preview }, enabled = enabled) {
                    Text(stringResource(if (preview) R.string.keep_editing else R.string.preview_draft))
                }
                val draftStyle = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = draftDirection(key.locale))
                if (preview) {
                    Text(text.title, style = MaterialTheme.typography.titleLarge.copy(textDirection = draftDirection(key.locale)))
                    Text(text.description, style = draftStyle)
                    item.pricing.targetMinor?.let { amount ->
                        val locale = LocalConfiguration.current.locales[0]
                        Text(stringResource(R.string.target_summary, money(amount, item.pricing.currency, locale)))
                    }
                    ListingThumbnails(record)
                } else {
                    OutlinedTextField(text.title, { model.changeListing(text.copy(title = it)) },
                        textStyle = draftStyle,
                        modifier = Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
                        label = { Text(stringResource(R.string.draft_title)) })
                    OutlinedTextField(text.description, { model.changeListing(text.copy(description = it)) },
                        textStyle = draftStyle,
                        modifier = Modifier.fillMaxWidth(), enabled = enabled, minLines = 5,
                        label = { Text(stringResource(R.string.draft_description)) })
                }
                if (!text.valid) Text(stringResource(R.string.draft_limits), color = MaterialTheme.colorScheme.error)
                Row {
                    Button(onClick = model::saveListing, enabled = enabled && text.valid) {
                        Text(stringResource(R.string.save_item))
                    }
                    TextButton(onClick = { replace = true }, enabled = enabled) {
                        Text(stringResource(R.string.regenerate))
                    }
                }
                for ((label, value) in listOf(R.string.copy_title to text.title, R.string.copy_description to text.description)) {
                    TextButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                            ClipData.newPlainText(context.getString(label), value),
                        )
                        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                    }, enabled = enabled && value.isNotBlank()) { Text(stringResource(label)) }
                }
                if (!draft.dirty && draft.saved != null) {
                    androidx.compose.runtime.key(draft.key, draft.saved) {
                        ExportPanel(model.portability, draft.saved?.id, key.channel == Channel.EBAY)
                    }
                }
                if (item.photos.isNotEmpty()) {
                    TextButton(onClick = {
                        sharing = true
                        scope.launch {
                            try {
                                val intent = withContext(Dispatchers.IO) { imageIntent(context, item.photos) }
                                context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_listing)))
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                Toast.makeText(context, R.string.share_failed, Toast.LENGTH_LONG).show()
                            } finally {
                                sharing = false
                            }
                        }
                    }, enabled = enabled) { Text(stringResource(R.string.share_listing) + " (${item.photos.size})") }
                }
            }
            if (!enabled) CircularProgressIndicator()
            model.draftMessage?.let { Text(stringResource(it)) }
            TextButton(onClick = leave, enabled = enabled) { Text(stringResource(R.string.back_to_catalog)) }
        }
    }
    if (replace || discard) {
        val cancel = { replace = false; discard = false }
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(if (replace) R.string.replace_draft else R.string.discard_title)) },
            confirmButton = {
                TextButton(onClick = {
                    if (replace) model.regenerateListing() else model.startListing(null)
                    cancel()
                }) { Text(stringResource(if (replace) R.string.regenerate else R.string.discard_changes)) }
            },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

@Composable
private fun ListingThumbnails(record: CatalogRecord) {
    val context = LocalContext.current
    val store = remember(context) { PhotoStore(context.filesDir.resolve("photos")) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        record.item.photos.forEachIndexed { index, photo ->
            val image by produceState<Result<Bitmap>?>(null, photo) {
                value = withContext(Dispatchers.IO) { runCatching { store.thumbnail(photo) } }
            }
            image?.getOrNull()?.let {
                Image(it.asImageBitmap(), stringResource(R.string.photos) + " ${index + 1}", Modifier.size(120.dp))
            }
            if (image?.isFailure == true) Text(stringResource(R.string.photo_failed))
        }
    }
}
