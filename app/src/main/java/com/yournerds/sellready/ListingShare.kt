package com.yournerds.sellready

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.yournerds.sellready.database.PhotoStore
import com.yournerds.sellready.database.sha256
import com.yournerds.sellready.domain.Photo
import java.util.UUID

// Called on IO after a seller action. Only verified listing copies enter the grant directory.
internal fun imageIntent(context: Context, photos: List<Photo>): Intent {
    require(photos.isNotEmpty())
    val store = PhotoStore(context.filesDir.resolve("photos"))
    val root = context.cacheDir.resolve("listing-share")
    val expiration = System.currentTimeMillis() - 86_400_000L
    root.listFiles()?.filter { it.lastModified() < expiration }?.forEach { it.deleteRecursively() }
    val batch = root.resolve(UUID.randomUUID().toString())
    check(batch.mkdirs())
    try {
        val uris = photos.mapIndexed { index, photo ->
            val copy = store.shareable(photo).copyTo(batch.resolve("photo-${index + 1}.jpg"))
            check(copy.sha256() == photo.sha256)
            FileProvider.getUriForFile(context, context.packageName + ".capture", copy)
        }
        return Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            clipData = ClipData.newRawUri("JPEG", uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } catch (failure: Exception) {
        batch.deleteRecursively()
        throw failure
    }
}
