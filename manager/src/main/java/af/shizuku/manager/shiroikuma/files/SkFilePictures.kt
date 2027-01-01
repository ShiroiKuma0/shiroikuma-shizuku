package af.shizuku.manager.shiroikuma.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Build
import android.util.LruCache
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The small pictures of the file dialog's tiles: a picture or a video as it looks, a package by its icon. Made off the main
 * thread, only for the tiles on the screen, and kept in memory while the app runs.
 */
private object SkFilePictures {
    private const val EDGE = 360
    /** Counted in kilobytes: a large tile's picture takes about half a megabyte. */
    private val kept = object : LruCache<String, Bitmap>(32 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }

    private fun key(file: File, e: SkFiles.Entry) = "${file.path}|${e.changed}|${e.size}"

    fun kept(file: File, e: SkFiles.Entry): Bitmap? = kept[key(file, e)]

    /** Null where the file has no picture to show, or it cannot be made. */
    fun make(context: Context, file: File, e: SkFiles.Entry): Bitmap? = runCatching {
        val kind = MimeTypeMap.getSingleton().getMimeTypeFromExtension(SkFiles.ending(e.name)).orEmpty()
        when {
            kind.startsWith("image/") -> image(file)
            kind.startsWith("video/") && Build.VERSION.SDK_INT >= 29 -> ThumbnailUtils.createVideoThumbnail(file, Size(EDGE, EDGE), null)
            SkFiles.ending(e.name) == "apk" -> context.packageManager.getPackageArchiveInfo(file.path, 0)?.applicationInfo
                ?.apply { sourceDir = file.path; publicSourceDir = file.path }?.loadIcon(context.packageManager)?.toBitmap(192, 192)
            else -> null
        }
    }.getOrNull()?.also { kept.put(key(file, e), it) }

    private fun image(file: File): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) runCatching { ThumbnailUtils.createImageThumbnail(file, Size(EDGE, EDGE), null) }.getOrNull()?.let { return it }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var by = 1
        while (bounds.outWidth / (by * 2) >= EDGE && bounds.outHeight / (by * 2) >= EDGE) by *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = by })
    }
}

/** The picture of [file] for its tile: at once where it is kept, else as soon as it is made; null while there is none. */
@Composable
internal fun rememberFilePicture(file: File, e: SkFiles.Entry): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val picture by produceState(SkFilePictures.kept(file, e)?.asImageBitmap(), file, e) {
        value = SkFilePictures.kept(file, e)?.asImageBitmap() ?: withContext(Dispatchers.IO) { SkFilePictures.make(context, file, e) }?.asImageBitmap()
    }
    return picture
}
