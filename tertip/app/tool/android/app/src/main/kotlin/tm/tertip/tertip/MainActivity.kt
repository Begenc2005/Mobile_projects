package tm.tertip.tertip

import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.File

class MainActivity : FlutterActivity() {
    private var pending: MethodChannel.Result? = null
    private var pendingContent: String? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "tertip/icon").setMethodCallHandler { call, result ->
            if (call.method == "setIcon") {
                result.success(setIcon(call.argument<String>("name") ?: "orange"))
            } else {
                result.notImplemented()
            }
        }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "tertip/backup").setMethodCallHandler { call, result ->
            when (call.method) {
                "saveDownloads" -> result.success(
                    saveDownloads(call.argument<String>("name") ?: "tertip_backup.json", call.argument<String>("content") ?: ""),
                )
                "createDocument" -> {
                    pending = result
                    pendingContent = call.argument<String>("content")
                    val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, call.argument<String>("name"))
                    try {
                        startActivityForResult(i, REQ_CREATE)
                    } catch (e: Exception) {
                        pending = null
                        result.success(false)
                    }
                }
                "pickImage" -> {
                    pending = result
                    val i = Intent(Intent.ACTION_GET_CONTENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("image/*")
                    try {
                        startActivityForResult(i, REQ_IMAGE)
                    } catch (e: Exception) {
                        pending = null
                        result.success(null)
                    }
                }
                "openDocument" -> {
                    pending = result
                    val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                    try {
                        startActivityForResult(i, REQ_OPEN)
                    } catch (e: Exception) {
                        pending = null
                        result.success(null)
                    }
                }
                else -> result.notImplemented()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_CREATE && requestCode != REQ_OPEN && requestCode != REQ_IMAGE) return
        val r = pending ?: return
        pending = null
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            r.success(if (requestCode == REQ_CREATE) false else null)
            return
        }
        if (requestCode == REQ_IMAGE) {
            r.success(if (resultCode == RESULT_OK && uri != null) avatarBase64(uri) else null)
            return
        }
        try {
            if (requestCode == REQ_CREATE) {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write((pendingContent ?: "").toByteArray()) }
                r.success(true)
            } else {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                r.success(text)
            }
        } catch (e: Exception) {
            r.success(if (requestCode == REQ_CREATE) false else null)
        }
    }

    /** Writes into Downloads/Tertip (kept even if the app is uninstalled). */
    private fun saveDownloads(name: String, content: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val rel = Environment.DIRECTORY_DOWNLOADS + "/Tertip/"
            var uri: Uri? = null
            contentResolver.query(
                coll, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(name, rel), null,
            )?.use { c -> if (c.moveToFirst()) uri = ContentUris.withAppendedId(coll, c.getLong(0)) }
            if (uri == null) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                }
                uri = contentResolver.insert(coll, values)
            }
            contentResolver.openOutputStream(uri!!, "wt")?.use { it.write(content.toByteArray()) }
            prune(coll, rel)
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Tertip")
            dir.mkdirs()
            File(dir, name).writeText(content)
            true
        }
    } catch (e: Exception) {
        android.util.Log.e("TertipBackup", "save failed", e)
        false
    }

    /** Keeps the 14 newest automatic backups this install created. */
    private fun prune(coll: Uri, rel: String) {
        try {
            val ids = mutableListOf<Long>()
            contentResolver.query(
                coll, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE 'tertip_backup_%'",
                arrayOf(rel), "${MediaStore.MediaColumns.DISPLAY_NAME} DESC",
            )?.use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
            ids.drop(14).forEach { contentResolver.delete(ContentUris.withAppendedId(coll, it), null, null) }
        } catch (_: Exception) {
        }
    }

    /** Enables the launcher alias with the requested colour, disables the rest. */
    private fun setIcon(name: String): Boolean = try {
        val names = listOf("orange", "coral", "pink", "purple", "indigo", "blue", "cyan", "mint", "green", "lime", "gold", "sand")
        val target = if (names.contains(name)) name else "orange"
        val pm = packageManager
        val on = android.content.ComponentName(this, "$packageName.Icon_$target")
        if (pm.getComponentEnabledSetting(on) != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            pm.setComponentEnabledSetting(on, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP)
            for (n in names) {
                if (n == target) continue
                pm.setComponentEnabledSetting(
                    android.content.ComponentName(this, "$packageName.Icon_$n"),
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP,
                )
            }
        }
        true
    } catch (e: Exception) {
        android.util.Log.e("TertipIcon", "setIcon failed", e)
        false
    }

    /** Square-cropped, EXIF-rotated 384px JPEG as base64. */
    private fun avatarBase64(uri: Uri): String? = try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }!!
        val rot = try {
            contentResolver.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
        if (rot != 0f) {
            val m = android.graphics.Matrix().apply { postRotate(rot) }
            bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        val side = minOf(bmp.width, bmp.height)
        val sq = android.graphics.Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val out = android.graphics.Bitmap.createScaledBitmap(sq, 384, 384, true)
        val bos = java.io.ByteArrayOutputStream()
        out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, bos)
        android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP)
    } catch (e: Exception) {
        android.util.Log.e("TertipAvatar", "pick failed", e)
        null
    }

    companion object {
        const val REQ_IMAGE = 703
        const val REQ_CREATE = 701
        const val REQ_OPEN = 702
    }
}
