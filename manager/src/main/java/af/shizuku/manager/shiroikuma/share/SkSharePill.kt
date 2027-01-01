package af.shizuku.manager.shiroikuma.share

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import android.content.ComponentName
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.appcompat.content.res.AppCompatResources

/**
 * A pill of the share dialog as it is by itself — an app ([component]) or a direct target ([link]) — and, with the
 * [SkShareLinks.Edit] made in its editor, as it is shown. A colour changes the glyph only, unless the frame and the text were
 * switched on too; an app's own icon and the picture a destination came with are never tinted. The small icon of the app at the
 * lower right says where the item goes, wherever the pill does not show the app's own icon alone.
 *
 * Ported from 書類管理, skui/SkSharePill.kt.
 */
internal class SkSharePill(
    /** Under which its place, its edits and whether it is hidden are kept */
    val key: String,
    val name: String,
    /** The icon of the app behind it; null when the app is gone */
    private val appIcon: Drawable?,
    val component: ComponentName? = null,
    val link: SkShareLinks.Link? = null,
) {
    fun with(link: SkShareLinks.Link) = SkSharePill(link.key, link.name, appIcon, null, link)

    fun shownName(edit: SkShareLinks.Edit?) = edit?.name ?: name

    /** Each use has bounds of its own. */
    fun app(): Drawable? = appIcon?.let { it.constantState?.newDrawable()?.mutate() ?: it }

    fun icon(context: Context, edit: SkShareLinks.Edit?): Drawable {
        val worn = edit?.picture?.let { SkSharePicture.decode(context, it) } ?: edit?.icon?.let { glyph(context, it, edit.color) }
        val base = worn ?: ownIcon(context)
        val app = app()
        // nothing to add where the icon is the app's own already
        return if (app != null && (worn != null || link?.picture != null)) SkShareIconDrawable(base, app, SkRoles[SkRole.DIALOG_GROUND]) else base
    }

    /** The first icon the editor offers */
    fun ownIcon(context: Context): Drawable = link?.pictureDrawable(context) ?: app() ?: SkIcons.drawable(context, Icon.SHARE, glyphColor, 28f)

    fun frameColor(edit: SkShareLinks.Edit?) = edit?.color?.takeIf { edit.colorsFrame } ?: SkRoles[SkRole.MENU_ROW_FRAME]

    fun textColor(edit: SkShareLinks.Edit?) = edit?.color?.takeIf { edit.colorsText } ?: glyphColor

    companion object {
        /** The colour of a glyph with "Own colours" */
        val glyphColor get() = SkRoles[SkRole.MENU_LABEL]

        /** The 25 glyphs of 書類管理's quick targets. The keys are the same in every app and stored: never renamed. */
        val GLYPHS = listOf(
            "folder" to R.drawable.sk_share_g_directory, "move" to R.drawable.sk_share_g_move, "send" to R.drawable.sk_share_g_send,
            "terminal" to R.drawable.sk_share_g_terminal, "movie" to R.drawable.sk_share_g_movie, "video" to R.drawable.sk_share_g_video,
            "image" to R.drawable.sk_share_g_image, "camera" to R.drawable.sk_share_g_camera, "audio" to R.drawable.sk_share_g_audio,
            "book" to R.drawable.sk_share_g_book, "document" to R.drawable.sk_share_g_document, "archive" to R.drawable.sk_share_g_archive,
            "android" to R.drawable.sk_share_g_android, "download" to R.drawable.sk_share_g_download, "cloud" to R.drawable.sk_share_g_cloud,
            "computer" to R.drawable.sk_share_g_computer, "sd" to R.drawable.sk_share_g_sd, "lock" to R.drawable.sk_share_g_lock,
            "home" to R.drawable.sk_share_g_home, "work" to R.drawable.sk_share_g_work, "star" to R.drawable.sk_share_g_star,
            "heart" to R.drawable.sk_share_g_heart, "bookmark" to R.drawable.sk_share_g_bookmark, "person" to R.drawable.sk_share_g_person,
            "bolt" to R.drawable.sk_share_g_bolt,
        )

        /** The colours the editor offers after "Own colours"; "…" opens the picker for any other. */
        val COLORS = intArrayOf(
            0xFF3399FF.toInt(), 0xFFFFFF00.toInt(), 0xFF8C8C00.toInt(), 0xFFFF2222.toInt(), 0xFFFF8800.toInt(),
            0xFF33DD33.toInt(), 0xFF00DDEE.toInt(), 0xFFFFFFFF.toInt(),
        )

        /** Null for a key of a newer build that this one does not know: the pill keeps its own icon then. */
        fun glyph(context: Context, key: String, color: Int?): Drawable? =
            GLYPHS.firstOrNull { it.first == key }?.let { AppCompatResources.getDrawable(context, it.second) }?.mutate()?.apply { setTint(color ?: glyphColor) }
    }
}

/** An icon with the small icon of an app at its lower right, on a disc of the ground */
private class SkShareIconDrawable(private val base: Drawable, private val app: Drawable, ground: Int) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ground }

    override fun draw(canvas: Canvas) {
        val b = bounds; val size = minOf(b.width(), b.height())
        if (size <= 0) return
        // a little smaller than the bounds, so that the small one can stand out of it
        val large = Math.round(size * 0.86f)
        base.setBounds(b.left, b.top, b.left + large, b.top + large)
        base.draw(canvas)
        val disc = size * 0.54f; val left = b.left + size - disc; val top = b.top + size - disc; val inset = disc * 0.08f
        canvas.drawCircle(left + disc / 2, top + disc / 2, disc / 2, fill)
        app.setBounds(Math.round(left + inset), Math.round(top + inset), Math.round(left + disc - inset), Math.round(top + disc - inset))
        app.draw(canvas)
    }

    override fun setAlpha(alpha: Int) { base.alpha = alpha; app.alpha = alpha; fill.alpha = alpha }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
