package af.shizuku.manager.shiroikuma.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import java.io.ByteArrayOutputStream

/**
 * The small pictures a share pill can wear: the icon of any app, or the middle square of a picture. Each is drawn once into a
 * PNG of 96 × 96 px and kept with the pill as Base64, so that it stays when the app or the picture is gone, and travels in the
 * export. Ported from 書類管理, skui/SkSharePicture.kt.
 */
internal object SkSharePicture {
    const val SIZE = 96

    fun encode(bitmap: Bitmap): String = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.let { Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP) }

    fun decode(c: Context, picture: String): Drawable? = runCatching {
        Base64.decode(picture, Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.toDrawable(c.resources)
    }.getOrNull()

    fun ofIcon(icon: Drawable): String {
        val bitmap = createBitmap(SIZE, SIZE)
        // the list shows the same drawable: its bounds are given back
        val was = icon.copyBounds()
        icon.setBounds(0, 0, SIZE, SIZE); icon.draw(Canvas(bitmap)); icon.bounds = was
        return encode(bitmap)
    }

    /** Reads the file, so not on the main thread. Null when it is no picture we can read. */
    fun ofFile(c: Context, uri: Uri): String? = try {
        // the size first: a photo is never decoded whole for a small square
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(c, uri) { BitmapFactory.decodeStream(it, null, o) }
        val shorter = minOf(o.outWidth, o.outHeight)
        if (shorter <= 0) null else {
            o.inJustDecodeBounds = false; o.inSampleSize = 1
            while (shorter / (o.inSampleSize * 2) >= SIZE) o.inSampleSize *= 2
            val turned = runCatching { open(c, uri) { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrNull() ?: 1
            open(c, uri) { BitmapFactory.decodeStream(it, null, o) }?.let { encode(middleSquare(it, turned)) }
        }
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    private fun <T> open(c: Context, uri: Uri, read: (java.io.InputStream) -> T): T? = c.contentResolver.openInputStream(uri)?.use(read)

    /** [turned] is the orientation a camera writes beside the picture. The middle square is the same one however it is turned. */
    internal fun middleSquare(source: Bitmap, turned: Int): Bitmap {
        val scale = SIZE.toFloat() / minOf(source.width, source.height)
        val m = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postScale(scale, scale)
            if (turned in setOf(2, 4, 5, 7)) postScale(-1f, 1f)
            postRotate(when (turned) { 3, 4 -> 180f; 5, 8 -> 270f; 6, 7 -> 90f; else -> 0f })
            postTranslate(SIZE / 2f, SIZE / 2f)
        }
        return createBitmap(SIZE, SIZE).also { Canvas(it).drawBitmap(source, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
    }
}
