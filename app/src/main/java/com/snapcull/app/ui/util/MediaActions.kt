package com.snapcull.app.ui.util

import android.content.Context
import android.content.Intent
import com.snapcull.app.data.model.MediaItem

/** Abre el selector del sistema para compartir la foto o vídeo. */
fun shareMedia(context: Context, item: MediaItem) {
    val mime = item.mimeType.ifBlank { if (item.isVideo) "video/*" else "image/*" }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, item.uri)
        if (!item.isVideo) {
            // Para imágenes, permitir también compartir como stream único en apps que lo esperan.
            clipData = android.content.ClipData.newRawUri(item.fileName, item.uri)
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, context.getString(com.snapcull.app.R.string.share)))
    }
}

/** Abre la foto o vídeo en la galería del sistema. */
fun openInGallery(context: Context, item: MediaItem) {
    val mime = item.mimeType.ifBlank { if (item.isVideo) "video/*" else "image/*" }
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(item.uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(view)
    }
}
