package af.shizuku.manager.shiroikuma.share

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the share dialog ([SkShare]) remembers: the order, the hidden apps and the direct targets — a place inside another app,
 * such as one paired device of 魔法絨毯. The contract between the 白い熊 apps is written down in 書類管理's
 * skui/SkShareDestination.kt: an app that answers ACTION_PICK lets one of its destinations be chosen and gives back an opaque
 * text, which goes with every later share. Ported from 白い熊 記事, sk/SkShareLinks.java; the edits and the pictures from
 * 書類管理, skui/SkShare.kt and skui/SkShareDestination.kt.
 */
internal object SkShareLinks {
    // both named in the manifest's queries
    private const val ACTION_PICK = "shiroikuma.action.PICK_SHARE_DESTINATION"
    private const val ACTION_SEND_TO = "shiroikuma.action.SEND_TO_DESTINATION"
    private const val EXTRA_DESTINATION = "shiroikuma.extra.SHARE_DESTINATION"
    private const val EXTRA_LABEL = "shiroikuma.extra.SHARE_DESTINATION_LABEL"

    private const val EXTRA_ICON = "shiroikuma.extra.SHARE_DESTINATION_ICON"
    private const val EXTRA_PROTECTED = "shiroikuma.extra.SHARE_DESTINATION_PROTECTED"

    /** The meta-data by which an app says that it takes text without a file */
    private const val META_TEXT = "shiroikuma.share.TEXT"

    private const val ORDER = ShiroikumaUiPrefs.PANEL_STATE_PREFIX + "share_order"
    private const val LINKS = ShiroikumaUiPrefs.PANEL_STATE_PREFIX + "share_links"
    private const val HIDDEN = ShiroikumaUiPrefs.PANEL_STATE_PREFIX + "share_hidden"
    private const val EDITS = ShiroikumaUiPrefs.PANEL_STATE_PREFIX + "share_edits"

    /** [name] and [picture] (a small PNG in Base64, encoded by us) are what the app gave: what was changed on the pill is an [Edit]. */
    class Link(val app: String, val destination: String, val name: String, val picture: String? = null) {
        val key get() = "link:$app:$destination"

        fun pictureDrawable(c: Context): Drawable? = picture?.let { SkSharePicture.decode(c, it) }
    }

    /** What was changed on a pill in its editor, only what differs; [icon] is a key of [SkSharePill.GLYPHS], [picture] ([SkSharePicture]) stands in its place. */
    data class Edit(
        val name: String?, val icon: String?, val color: Int?, val colorsFrame: Boolean, val colorsText: Boolean,
        val picture: String? = null, val isAppIcon: Boolean = false,
    ) {
        val isChanged get() = name != null || icon != null || color != null || picture != null
    }

    /** A destination that was just chosen; [isProtected]: its name and picture are to be looked at before anything is kept */
    class Picked(val link: Link, val isProtected: Boolean)

    private fun array(c: Context, key: String): JSONArray =
        runCatching { JSONArray(ShiroikumaUiPrefs.prefs(c).getString(key, "[]")) }.getOrDefault(JSONArray())

    private fun texts(c: Context, key: String): List<String> = array(c, key).let { a -> (0 until a.length()).map { a.optString(it) } }

    private fun store(c: Context, key: String, value: JSONArray) = ShiroikumaUiPrefs.setString(c, key, value.toString())

    // ---- the order

    fun order(c: Context): List<String> = texts(c, ORDER)

    fun setOrder(c: Context, order: List<String>) = store(c, ORDER, JSONArray(order))

    fun resetOrder(c: Context) = ShiroikumaUiPrefs.reset(c, ORDER)

    /**
     * The dialog shows only the apps for the kind of thing that is shared. Those of [stored] that are not among the [shown]
     * stay behind the one they used to follow.
     */
    fun merge(stored: List<String>, shown: List<String>): List<String> {
        val merged = ArrayList<String>(); val behind = HashMap<String, ArrayList<String>>()
        var last: String? = null
        for (key in stored) when {
            key in shown -> last = key
            last == null -> merged += key
            else -> behind.getOrPut(last) { ArrayList() } += key
        }
        for (key in shown) { merged += key; behind[key]?.let { merged += it } }
        return merged
    }

    // ---- the direct targets, and what was changed on the pills

    fun all(c: Context): List<Link> = array(c, LINKS).let { a ->
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { Link(it.optString("app"), it.optString("destination"), it.optString("name"), it.optString("picture").ifEmpty { null }) }
                ?.takeIf { it.app.isNotEmpty() && it.destination.isNotEmpty() }
        }
    }

    /** By the key of the pill. That of an app that is gone stays: it may come back. */
    fun edits(c: Context): Map<String, Edit> = runCatching {
        val all = JSONObject(ShiroikumaUiPrefs.prefs(c).getString(EDITS, null) ?: "{}")
        all.keys().asSequence().mapNotNull { key ->
            all.optJSONObject(key)?.let {
                key to Edit(it.optString("name").ifEmpty { null }, it.optString("icon").ifEmpty { null }, if (it.has("color")) it.optInt("color") else null, it.optBoolean("frame"), it.optBoolean("text"),
                    it.optString("picture").ifEmpty { null }, it.optBoolean("app_icon"))
            }
        }.toMap()
    }.getOrDefault(emptyMap())

    fun setEdit(c: Context, key: String, edit: Edit?) =
        ShiroikumaUiPrefs.prefs(c).edit { edits(if (edit != null) edits(c) + (key to edit) else edits(c) - key) }

    private fun SharedPreferences.Editor.edits(edits: Map<String, Edit>) = putString(EDITS, JSONObject().apply {
        for ((key, e) in edits) put(key, JSONObject().apply {
            e.name?.let { put("name", it) }; e.icon?.let { put("icon", it) }; e.color?.let { put("color", it) }
            if (e.colorsFrame) put("frame", true)
            if (e.colorsText) put("text", true)
            e.picture?.let { put("picture", it); if (e.isAppIcon) put("app_icon", true) }
        })
    }.toString())

    private fun SharedPreferences.Editor.links(links: List<Link>) = putString(LINKS, JSONArray(links.map {
        JSONObject().put("app", it.app).put("destination", it.destination).put("name", it.name).apply { it.picture?.let { p -> put("picture", p) } }
    }).toString())

    /**
     * Puts [link] in the place of the one with [oldKey], or before all others where that is null. Another destination is another
     * key: its place and its edits go along, all in one write. False, and nothing written, when another pill has it already.
     */
    fun save(c: Context, oldKey: String?, link: Link, edit: Edit?): Boolean {
        val key = link.key; val links = all(c).toMutableList()
        if (key != oldKey && links.any { it.key == key }) return false
        val at = links.indexOfFirst { it.key == oldKey }
        if (at >= 0) links[at] = link else links += link
        val order = moved(order(c), oldKey, key)
        val edits = edits(c) - key - listOfNotNull(oldKey).toSet()
        ShiroikumaUiPrefs.prefs(c).edit {
            links(links)
            putString(ORDER, JSONArray(order).toString())
            edits(if (edit != null) edits + (key to edit) else edits)
        }
        return true
    }

    /** The order with [key] where [oldKey] stood; a new one stands first. */
    fun moved(order: List<String>, oldKey: String?, key: String): List<String> = when (oldKey) {
        null -> listOf(key) + (order - key)
        key -> order
        else -> (order - key).map { if (it == oldKey) key else it }
    }

    fun remove(c: Context, link: Link) = ShiroikumaUiPrefs.prefs(c).edit {
        links(all(c).filter { it.key != link.key })
        putString(ORDER, JSONArray(order(c) - link.key).toString())
        edits(edits(c) - link.key)
    }

    // ---- the hidden apps

    fun hidden(c: Context): List<String> = texts(c, HIDDEN)

    fun setHidden(c: Context, component: String, hide: Boolean) =
        store(c, HIDDEN, JSONArray(hidden(c).filter { it != component } + if (hide) listOf(component) else emptyList()))

    // ---- the other app

    /** The apps that have places of their own to offer: package and name. */
    fun offering(c: Context): Map<String, String> =
        c.packageManager.queryIntentActivities(Intent(ACTION_PICK), PackageManager.MATCH_DEFAULT_ONLY)
            .filter { it.activityInfo.exported && it.activityInfo.packageName != c.packageName }
            .associate { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(c.packageManager).toString() }

    /** Asks [app] for one of its destinations, and marks [current] there as the present one. */
    fun picking(app: String, current: String?): Intent = Intent(ACTION_PICK).setPackage(app).apply { current?.let { putExtra(EXTRA_DESTINATION, it) } }

    /** What the app answered; null when nothing was chosen. */
    fun picked(c: Context, app: String, answer: Intent?): Picked? {
        val destination = answer?.getStringExtra(EXTRA_DESTINATION)?.takeIf { it.isNotEmpty() } ?: return null
        val name = answer.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() } ?: c.getString(R.string.sk_share_unnamed)
        return Picked(Link(app, destination, name, picture(answer.getByteArrayExtra(EXTRA_ICON))), answer.getBooleanExtra(EXTRA_PROTECTED, false))
    }

    // It comes from another app: its size is looked at before it is decoded, and what is kept is encoded anew. One that is not
    // as agreed is left out.
    private fun picture(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty() || bytes.size > 128 * 1024) return null
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outMimeType != "image/png" || o.outWidth !in 1..96 || o.outHeight !in 1..96) return null
            SkSharePicture.encode(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!)
        }.getOrNull()
    }

    private fun answering(c: Context, intent: Intent): ActivityInfo? =
        c.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_META_DATA).firstOrNull { it.activityInfo.exported }?.activityInfo

    /** The intent that sends the text of [send] as it is; null when the app does not say that it takes text without a file. */
    fun sendingText(c: Context, link: Link, send: Intent): Intent? {
        val intent = Intent(ACTION_SEND_TO).setPackage(link.app).setType("text/plain")
        val to = answering(c, intent)?.takeIf { it.metaData?.getBoolean(META_TEXT) == true } ?: return null
        intent.component = ComponentName(to.packageName, to.name)
        send.getStringExtra(Intent.EXTRA_SUBJECT)?.let { intent.putExtra(Intent.EXTRA_SUBJECT, it) }
        return intent.putExtra(Intent.EXTRA_TEXT, send.getCharSequenceExtra(Intent.EXTRA_TEXT)).putExtra(EXTRA_DESTINATION, link.destination)
    }

    /** The intent that sends [files] to the target at once; null when the app is gone or does not take them. */
    fun sending(c: Context, link: Link, files: ArrayList<Uri>, type: String): Intent? {
        // first the app's own small dialog over our screen, else its ordinary share
        for (action in listOf(ACTION_SEND_TO, if (files.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)) {
            val intent = Intent(action).setPackage(link.app).setType(type)
            val to = answering(c, intent) ?: continue
            intent.component = ComponentName(to.packageName, to.name)
            intent.putExtra(EXTRA_DESTINATION, link.destination)
            if (files.size > 1) intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, files) else intent.putExtra(Intent.EXTRA_STREAM, files[0])
            // the system fills the clip data for its own send actions only, and the right to read goes by the clip data
            intent.clipData = ClipData.newRawUri("", files[0]).apply { files.drop(1).forEach { addItem(ClipData.Item(it)) } }
            return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return null
    }

    /** Text on its way to a target that takes files; what is left of earlier days is cleared away. */
    fun textFile(c: Context, title: String?, text: String): Uri {
        val root = File(c.cacheDir, "share"); val now = System.currentTimeMillis()
        root.listFiles()?.filter { now - it.lastModified() > 24 * 3600 * 1000L }?.forEach { it.deleteRecursively() }
        val dir = File(root, now.toString()).apply { mkdirs() }
        val name = (title?.takeIf { it.isNotBlank() } ?: c.getString(R.string.app_name)).replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(60)
        val file = File(dir, "$name.txt").apply { writeText(text) }
        return FileProvider.getUriForFile(c, c.packageName + ".fileprovider", file)
    }
}
