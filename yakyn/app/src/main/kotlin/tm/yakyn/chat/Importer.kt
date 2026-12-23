package tm.yakyn.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tm.yakyn.core.FileRef
import tm.yakyn.core.MessageKind
import tm.yakyn.data.Blobs

/** Takes pictures, videos and files in from other apps and makes them ready to be sent. */
class Importer(private val context: Context, private val blobs: Blobs) {
    class Prepared(val kind: MessageKind, val file: FileRef)

    suspend fun prepare(uri: Uri): Prepared = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = name(uri)
        val mime = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        when {
            mime == "image/gif" -> raw(uri, name, mime, MessageKind.Image)
            mime.startsWith("image/") && !mime.contains("svg") ->
                runCatching { picture(uri, name) }.getOrElse { raw(uri, name, mime, MessageKind.File) }
            mime.startsWith("video/") -> raw(uri, name, mime, MessageKind.Video)
            else -> raw(uri, name, mime, MessageKind.File)
        }
    }

    private fun name(uri: Uri): String {
        val shown = if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull()
        } else {
            null
        }
        return shown ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /** Photos are scaled to a size no screen can tell from the original and lose their location. */
    private suspend fun picture(uri: Uri, name: String): Prepared {
        val bitmap = decode(uri, LARGEST)
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        val hash = blobs.add(bytes)
        val file = FileRef(
            hash, name.substringBeforeLast('.') + ".jpg", "image/jpeg", bytes.size.toLong(), bitmap.width, bitmap.height,
            thumb = thumb(bitmap, 28, 40),
        )
        return Prepared(MessageKind.Image, file)
    }

    private suspend fun raw(uri: Uri, name: String, mime: String, kind: MessageKind): Prepared {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot read $uri")
        val (hash, size) = blobs.add(input)
        var file = FileRef(hash, name, mime, size)
        val stored = blobs.file(hash)
        if (kind == MessageKind.Video) file = describeVideo(stored, file)
        if (kind == MessageKind.Image) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(stored.path, bounds)
            file = file.copy(width = bounds.outWidth.coerceAtLeast(1), height = bounds.outHeight.coerceAtLeast(1))
        }
        return Prepared(kind, file)
    }

    private fun describeVideo(stored: File, file: FileRef): FileRef = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(stored.path)
            fun number(key: Int) = retriever.extractMetadata(key)?.toLongOrNull() ?: 0
            val turned = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
            val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
            val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            file.copy(
                width = if (turned) height else width, height = if (turned) width else height,
                durationMs = number(MediaMetadataRetriever.METADATA_KEY_DURATION),
                thumb = retriever.getFrameAtTime(0)?.let { thumb(it, 220, 48) },
            )
        } finally {
            retriever.release()
        }
    }.getOrDefault(file)

    /** A square avatar or a wide cover, cut from the middle. */
    suspend fun profilePicture(uri: Uri, wide: Boolean): String = withContext(Dispatchers.IO) {
        val source = decode(uri, 1600)
        val ratio = if (wide) 2f else 1f
        val width = minOf(source.width.toFloat(), source.height * ratio)
        val height = width / ratio
        val cut = Bitmap.createBitmap(
            source, ((source.width - width) / 2).toInt(), ((source.height - height) / 2).toInt(), width.toInt(), height.toInt(),
        )
        val target = if (wide) 1200 else 640
        val scaled = if (cut.width > target) cut.scale(target, (target / ratio).toInt()) else cut
        blobs.add(ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 87, it) }.toByteArray())
    }

    private fun decode(uri: Uri, largest: Int): Bitmap {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > largest) {
                    val scale = largest / longest.toFloat()
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
            }
        }
        fun open() = resolver.openInputStream(uri) ?: throw IOException("cannot read $uri")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = Integer.highestOneBit((maxOf(bounds.outWidth, bounds.outHeight) / largest).coerceAtLeast(1))
        val rough = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: throw IOException("not a picture")
        val degrees = when (open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = minOf(1f, largest / maxOf(rough.width, rough.height).toFloat())
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(degrees)
        }
        return Bitmap.createBitmap(rough, 0, 0, rough.width, rough.height, matrix, true)
    }

    private fun thumb(bitmap: Bitmap, longest: Int, quality: Int): String {
        val scale = longest / maxOf(bitmap.width, bitmap.height).toFloat()
        val small = bitmap.scale((bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1))
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private companion object {
        const val LARGEST = 2560
    }
}
