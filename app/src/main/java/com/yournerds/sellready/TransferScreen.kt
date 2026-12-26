package com.yournerds.sellready

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.FileProvider
import com.yournerds.sellready.database.*
import com.yournerds.sellready.i18n.R
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

@Composable
internal fun TransferScreen(service: Portability, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<ImportPreview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var reviewed by remember { mutableStateOf(false) }
    var replace by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = null
            reviewed = false
            replace = false
            try {
                plan = service.preview {
                    require(uri.scheme == "content")
                    requireNotNull(context.contentResolver.openInputStream(uri))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = R.string.import_failed
            } finally { busy = false }
        }
    }
    DisposableEffect(Unit) { onDispose { if (!busy) plan?.close() } }
    BackHandler { if (!busy) back() }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.transfer), style = MaterialTheme.typography.headlineSmall)
            val preview = plan
            if (busy) CircularProgressIndicator() else if (preview == null) {
                ExportPanel(service)
                HorizontalDivider()
                Text(stringResource(R.string.import_hint))
                Button(onClick = {
                    try { pick.launch(arrayOf("*/*")) } catch (_: Exception) { message = R.string.import_failed }
                }) { Text(stringResource(R.string.inspect_file)) }
            } else {
                Text(stringResource(R.string.preview_counts, preview.newItems, preview.identical, preview.conflicts.size,
                    preview.movementCount, preview.draftCount, preview.imageCount))
                if (preview.saleEventCount > 0) Text(stringResource(R.string.sales_count, preview.saleEventCount))
                if (preview.csv) Text(stringResource(R.string.partial_csv))
                if (preview.privateFiles > 0) Text(stringResource(R.string.original_warning))
                Text(preview.newNames.take(20).joinToString("\n"))
                if (preview.conflicts.isNotEmpty()) {
                    Text(stringResource(R.string.conflicts) + "\n" + preview.conflicts.joinToString(", ") { isolate(it) })
                    if (preview.replaceable.isNotEmpty()) {
                        Text(preview.replaceable.joinToString(", ") { isolate(it) })
                        Toggle(R.string.replace_fields, replace) { replace = it }
                    }
                    Toggle(R.string.keep_local, reviewed) { reviewed = it }
                }
                Button(enabled = (preview.conflicts.isEmpty() || reviewed) && (preview.newItems > 0 || replace),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                service.commit(preview, reviewed, replace)
                                message = R.string.transfer_done
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                message = R.string.import_failed
                            } finally {
                                plan = null
                                busy = false
                            }
                        }
                    }) { Text(stringResource(R.string.commit_import)) }
                TextButton(onClick = { preview.close(); plan = null }) { Text(stringResource(R.string.discard_changes)) }
            }
            message?.let { Text(stringResource(it)) }
            TextButton(enabled = !busy, onClick = back) { Text(stringResource(R.string.back_to_catalog)) }
        }
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, update: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Checkbox(checked, update)
        Text(stringResource(label))
    }
}

@Composable
internal fun ExportPanel(service: Portability, draftId: String? = null, ebay: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var include by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<Int?>(null) }
    var fingerprint by rememberSaveable { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val file = pending?.let { File(it) }
        pending = null
        val uri = result.data?.data
        if (file == null || result.resultCode != Activity.RESULT_OK || uri == null) {
            file?.delete()
        } else scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                }
                status = R.string.transfer_done
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = R.string.export_failed
            } finally {
                file.delete()
                busy = false
            }
        }
    }
    fun prepare(kind: ExportKind, templateUri: Uri? = null, share: Boolean = false) {
        busy = true
        status = null
        fingerprint = null
        scope.launch {
            val work = if (share) context.cacheDir.resolve("listing-export") else context.cacheDir.resolve("export")
            val output = work.resolve(UUID.randomUUID().toString()).resolve(kind.filename)
            val template = output.parentFile!!.resolve("template")
            try {
                withContext(Dispatchers.IO) {
                    check(output.parentFile!!.mkdirs())
                    work.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }
                        ?.forEach { it.deleteRecursively() }
                    if (templateUri != null) {
                        require(templateUri.scheme == "content")
                        requireNotNull(context.contentResolver.openInputStream(templateUri)).use { input ->
                            template.outputStream().use { out ->
                                val buffer = ByteArray(8192)
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    require(out.channel.position() + n <= 2097152L)
                                    out.write(buffer, 0, n)
                                }
                            }
                        }
                    }
                    service.export(kind, output, template.takeIf { it.exists() }, draftId)
                }
                if (template.exists()) fingerprint = withContext(Dispatchers.IO) { template.sha256() }
                if (share) {
                    check(kind == ExportKind.LISTING)
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".capture", output)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = kind.mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri(kind.filename, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                } else {
                    pending = output.path
                    save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = kind.mime
                        putExtra(Intent.EXTRA_TITLE, kind.filename)
                    })
                }
            } catch (e: CancellationException) {
                output.delete()
                throw e
            } catch (_: Exception) {
                output.delete()
                pending = null
                status = if (kind == ExportKind.EBAY) R.string.template_failed else R.string.export_failed
            } finally {
                template.delete()
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) prepare(ExportKind.EBAY, it)
    }
    val enabled = !busy && pending == null
    if (draftId == null) {
        Text(stringResource(R.string.backup_hint))
        Toggle(R.string.original_warning, include) { include = it }
        Button(enabled = enabled, onClick = {
            prepare(if (include) ExportKind.PRIVATE else ExportKind.BACKUP)
            include = false
        }) { Text(stringResource(R.string.save_backup)) }
        Text(stringResource(R.string.partial_hint))
        Row {
            TextButton(enabled = enabled, onClick = { prepare(ExportKind.JSON) }) { Text("JSON") }
            TextButton(enabled = enabled, onClick = { prepare(ExportKind.CSV) }) { Text("CSV") }
        }
    } else {
        Text(stringResource(R.string.public_hint))
        TextButton(enabled = enabled, onClick = { prepare(ExportKind.MARKDOWN) }) { Text("Markdown") }
        TextButton(enabled = enabled, onClick = { prepare(ExportKind.LISTING) }) { Text(stringResource(R.string.save_listing_zip)) }
        TextButton(enabled = enabled, onClick = { prepare(ExportKind.LISTING, share = true) }) { Text(stringResource(R.string.share_listing_zip)) }
        if (ebay) {
            TextButton(enabled = enabled, onClick = {
                try { picker.launch(arrayOf("*/*")) } catch (_: Exception) { status = R.string.template_failed }
            }) { Text(stringResource(R.string.choose_template)) }
            fingerprint?.let { Text("SHA-256 · ${isolate(it)}") }
        }
    }
    if (busy) CircularProgressIndicator()
    status?.let { Text(stringResource(it)) }
}
