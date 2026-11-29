package af.shizuku.manager.shiroikuma.chrome

import android.content.Context
import android.view.MenuItem
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Does
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import java.util.WeakHashMap

/**
 * Fork: what a menu item does. A menu item carries no "opens something" or "deletes" flag, so
 * this is told, in this order, from what the call site said with [mark], from the item's
 * resource name, and from its label: the icon a row shows when it brings none, the colour that
 * icon takes, whether the row gets a › and whether it is red.
 *
 * Most popups of this app are built in code with plain numbers for ids, which have no resource
 * name; those sites call [mark] for each row.
 */
object MenuPills {
    data class What(
        val icon: Icon,
        val does: Does,
        val opens: Boolean = false,
        val destructive: Boolean = false,
    )

    private val marked = WeakHashMap<MenuItem, What>()

    /** Says what [item] does; returns the item, so it chains after `menu.add(…)` */
    fun mark(
        item: MenuItem,
        icon: Icon,
        does: Does = Does.VIEW,
        opens: Boolean = false,
        destructive: Boolean = false,
    ): MenuItem {
        synchronized(marked) { marked[item] = What(icon, does, opens, destructive) }
        return item
    }

    private val byKeyword: List<Pair<Regex, What>> =
        listOf(
            Regex("delete|remove|uninstall|cleanup|clean_up|clear|forget|revoke|wipe|purge") to What(Icon.DELETE, Does.DELETE, destructive = true),
            Regex("stop|kill|block|lock|disable|freeze|hide|hidden|deny|suspend|mute") to What(Icon.BLOCK, Does.BLOCK),
            Regex("export|import|share|copy|backup|restore|save|download|upload") to What(Icon.EXPORT, Does.SHARE),
            Regex("start|run|deploy|connect|pair|install|test|sync|refresh|restart|retry|grant|allow|enable") to
                What(Icon.PLAY, Does.CONNECT),
            Regex("add|new|create") to What(Icon.ADD, Does.MESSAGE),
            Regex("edit|rename|script|command|terminal|shell") to What(Icon.EDIT, Does.MESSAGE),
            Regex("app|package|select|multiple|profile|owner|user") to What(Icon.LAYERS, Does.CONTACT),
            Regex("history|log|changelog|recent") to What(Icon.HISTORY, Does.VIEW, opens = true),
            Regex("help|knowledge|guide|learn|about|doc|hint|faq") to What(Icon.INFO, Does.VIEW, opens = true),
            Regex("search|find|show|view|info|detail|stat") to What(Icon.EYE, Does.VIEW),
            Regex("setting|option|preference|config|custom|compat|step") to What(Icon.SLIDERS, Does.VIEW, opens = true),
        )

    private val plain = What(Icon.RIGHT, Does.VIEW)

    /** Whether [item] is one this table can tell apart: marked by its site, or a named resource */
    fun isKnown(
        context: Context,
        item: MenuItem,
    ): Boolean = synchronized(marked) { marked.containsKey(item) } || named(context, item.itemId) != null

    fun of(
        context: Context,
        item: MenuItem,
    ): What {
        synchronized(marked) { marked[item] }?.let { return it }
        val byId = named(context, item.itemId)
        if (byId != null) return byId
        // an item built in code: its label is all there is (English names only match here, so a
        // site whose rows matter says what they do with mark())
        val label = item.title?.toString()?.lowercase().orEmpty()
        return byKeyword.firstOrNull { it.first.containsMatchIn(label) }?.second ?: plain
    }

    fun of(
        context: Context,
        id: Int,
    ): What = named(context, id) ?: plain

    /** What the resource name of [id] says, or null when it is no resource or says nothing */
    fun named(
        context: Context,
        id: Int,
    ): What? {
        // ids below the application's range are plain numbers given in code, not resources
        if (id == 0 || id == -1 || (id ushr 24) == 0) return null
        val name = runCatching { context.resources.getResourceEntryName(id) }.getOrNull()?.lowercase() ?: return null
        return byKeyword.firstOrNull { it.first.containsMatchIn(name) }?.second
    }
}
