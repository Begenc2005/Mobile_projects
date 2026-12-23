package tm.yakyn.service

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import tm.yakyn.data.Blobs
import tm.yakyn.data.Message

/** Hands files to other apps. They are stored without names, so they get a link with one. */
object Share {
    const val CATEGORY = "tm.yakyn.SHARE"

    private fun authority(context: Context) = "${context.packageName}.files"

    fun uri(context: Context, blobs: Blobs, message: Message): Uri {
        val hash = message.fileHash!!
        val type = MimeTypeMap.getSingleton().getExtensionFromMimeType(message.mime)
        val name = message.fileName?.ifBlank { null } ?: "yakyn-${hash.take(8)}"
        val full = if ('.' in name || type == null) name else "$name.$type"
        return FileProvider.getUriForFile(context, authority(context), blobs.file(hash), full)
    }

    fun open(context: Context, blobs: Blobs, message: Message): Boolean = start(
        context,
        Intent(Intent.ACTION_VIEW).setDataAndType(uri(context, blobs, message), message.mime ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )

    fun send(context: Context, blobs: Blobs, message: Message): Boolean {
        val uri = uri(context, blobs, message)
        val intent = Intent(Intent.ACTION_SEND).setType(message.mime ?: "*/*").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = android.content.ClipData.newRawUri(null, uri)
        return start(context, Intent.createChooser(intent, null))
    }

    fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    /** A place for the camera app to put its picture. */
    fun cameraTarget(context: Context, video: Boolean): Pair<File, Uri> {
        val directory = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(directory, "${System.currentTimeMillis()}.${if (video) "mp4" else "jpg"}")
        return file to FileProvider.getUriForFile(context, authority(context), file)
    }
}
