package com.yournerds.sellready

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.yournerds.sellready.i18n.R
import com.yournerds.sellready.database.PhotoStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MediaEditor(model: CatalogViewModel, state: EditorState) {
    val context = LocalContext.current
    val dir = context.filesDir.resolve("photos")
    val enabled = !model.working
    val add = enabled && state.photos.size < 12
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) model.readMedia(dir, false) {
            require(uri.scheme == "content")
            requireNotNull(context.contentResolver.openInputStream(uri))
        }
    }
    val camera = rememberLauncherForActivityResult(TakePicture()) { success ->
        val file = model.capture
        model.capture = null
        if (success && file != null) model.readMedia(dir, model.scanning, file) { file.inputStream() }
        else file?.delete()
    }
    fun capture(scan: Boolean) {
        try {
            val folder = context.cacheDir.resolve("capture")
            folder.mkdirs()
            val file = File.createTempFile("image", ".jpg", folder)
            model.capture = file
            model.scanning = scan
            camera.launch(FileProvider.getUriForFile(context, context.packageName + ".capture", file))
        } catch (_: Exception) {
            model.capture?.delete()
            model.capture = null
            model.mediaError = R.string.camera_failed
        }
    }
    TextButton(onClick = { capture(true) }, enabled = enabled) { Text(stringResource(R.string.scan_code)) }
    Text(stringResource(R.string.photos) + " (${state.photos.size}/12)", style = MaterialTheme.typography.titleMedium)
    Row {
        TextButton(onClick = { capture(false) }, enabled = add) { Text(stringResource(R.string.take_photo)) }
        TextButton(onClick = {
            try {
                picker.launch(arrayOf("image/*"))
            } catch (_: Exception) {
                model.mediaError = R.string.photo_failed
            }
        }, enabled = add) { Text(stringResource(R.string.import_photo)) }
    }
    model.mediaError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    state.photos.forEachIndexed { index, id ->
        key(id) {
            val image by produceState<Result<Bitmap>?>(null, id) {
                value = withContext(Dispatchers.IO) { runCatching { PhotoStore(dir).thumbnail(id) } }
            }
            image?.getOrNull()?.let {
                Image(it.asImageBitmap(), stringResource(R.string.photos) + " ${index + 1}",
                    Modifier.fillMaxWidth().height(180.dp))
            }
            if (image?.isFailure == true) Text(stringResource(R.string.photo_failed))
            Row {
                TextButton(onClick = {
                    val keys = state.photos.toMutableList()
                    keys.add(index - 1, keys.removeAt(index))
                    model.photos(keys)
                }, enabled = enabled && index > 0) { Text(stringResource(R.string.move_up)) }
                TextButton(onClick = { model.photos(state.photos - id) }, enabled = enabled) {
                    Text(stringResource(R.string.remove_photo))
                }
            }
        }
    }
}
