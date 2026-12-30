package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import android.content.Context

/**
 * What the filter heads remember, per screen: whether the fold-under is open and in which size, the
 * order of the group lines and of the chips in each, and the pinned filters. Kept in the store of
 * the 白い熊 雫 UI page under one prefix, so it travels in that page's export (category “filters”).
 */
object FilterLookPrefs {
    private const val LIST_SEP = "\u001F"
    private const val P = ShiroikumaUiPrefs.FILTER_STATE_PREFIX

    fun isOpen(
        context: Context,
        screen: String,
    ) = ShiroikumaUiPrefs.prefs(context).getBoolean("$P$screen.open", false)

    fun setOpen(
        context: Context,
        screen: String,
        open: Boolean,
    ) = ShiroikumaUiPrefs.setBool(context, "$P$screen.open", open)

    fun isWide(
        context: Context,
        screen: String,
    ) = ShiroikumaUiPrefs.prefs(context).getBoolean("$P$screen.wide", false)

    fun setWide(
        context: Context,
        screen: String,
        wide: Boolean,
    ) = ShiroikumaUiPrefs.setBool(context, "$P$screen.wide", wide)

    private fun list(
        context: Context,
        key: String,
    ): List<String>? =
        runCatching { ShiroikumaUiPrefs.prefs(context).getString(key, null) }
            .getOrNull()
            ?.split(LIST_SEP)
            ?.filter { it.isNotEmpty() }

    private fun put(
        context: Context,
        key: String,
        values: List<String>,
    ) = ShiroikumaUiPrefs.setString(context, key, values.joinToString(LIST_SEP))

    fun groupOrder(
        context: Context,
        screen: String,
    ): List<String> = list(context, "$P$screen.groups").orEmpty()

    fun setGroupOrder(
        context: Context,
        screen: String,
        order: List<String>,
    ) = put(context, "$P$screen.groups", order)

    fun chipOrder(
        context: Context,
        screen: String,
        group: String,
    ): List<String> = list(context, "$P$screen.chips.$group").orEmpty()

    fun setChipOrder(
        context: Context,
        screen: String,
        group: String,
        order: List<String>,
    ) = put(context, "$P$screen.chips.$group", order)

    /** null while nothing was ever pinned or unpinned on [screen]: its built pins hold */
    fun pins(
        context: Context,
        screen: String,
    ): List<String>? = list(context, "$P$screen.pins")

    fun setPins(
        context: Context,
        screen: String,
        pins: List<String>,
    ) = put(context, "$P$screen.pins", pins)

    /** Built order and built pins again, on every screen; what is folded stays as it is */
    fun resetOrder(context: Context) {
        val prefs = ShiroikumaUiPrefs.prefs(context)
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith(P) && (it.endsWith(".groups") || it.endsWith(".pins") || ".chips." in it) }
            .forEach { editor.remove(it) }
        editor.apply()
    }
}
