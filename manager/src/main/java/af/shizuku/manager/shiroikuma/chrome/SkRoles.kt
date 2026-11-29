package af.shizuku.manager.shiroikuma.chrome

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Fork: the store of the colour roles ([SkRole]).
 *
 * A role is an int in the 白い熊 雫 UI preferences (`shiroikuma_ui`, the file of
 * `ShiroikumaUiPrefs`) under its key; a role that is not stored shows its default, which derives
 * from the foundation roles — so changing the accent moves everything that was never set by
 * itself. The foundation roles keep the keys of the older colour knobs (`color_accent`, …), so a
 * colour set before the roles existed keeps its meaning. Living in that file, the roles travel in
 * the export ZIP with the rest of the page (the colours category).
 */
object SkRoles {
    /** The preferences file the roles live in — the same file as `ShiroikumaUiPrefs.PREFS_NAME` */
    const val PREFS_NAME = "shiroikuma_ui"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cache: IntArray? = null

    private val keys: Set<String> by lazy { SkRole.entries.mapTo(HashSet()) { it.key } }

    /** Bumped whenever a stored role changed; screens built from older colours rebuild */
    @Volatile
    var generation = 1
        private set

    // held strongly: SharedPreferences keeps its listeners weakly
    private val listener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // sizes, fonts, fold state and section order are not colours
            if (key == null || key in keys) invalidate()
        }

    fun attach(context: Context) {
        val app = context.applicationContext ?: context
        if (appContext === app) return
        appContext = app
        runCatching { prefs()?.registerOnSharedPreferenceChangeListener(listener) }
        // anything read before the store was reachable was a default
        invalidate()
    }

    /** The application context the store was attached with, if it was */
    fun context(): Context? = appContext

    private fun prefs(): SharedPreferences? =
        runCatching { appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()

    private fun invalidate() {
        cache = null
        generation++
    }

    /** Reads the store again: after an import, or any write that went round [set] */
    fun reload() = invalidate()

    private fun compute(prefs: SharedPreferences?): IntArray {
        val values = arrayOfNulls<Int>(SkRole.entries.size)

        fun of(role: SkRole): Int {
            values[role.ordinal]?.let { return it }
            val stored =
                runCatching { if (prefs != null && prefs.contains(role.key)) prefs.getInt(role.key, 0) else null }.getOrNull()
            val value = stored ?: skRoleDefault(role, ::of, ::alpha) { mix(of(SkRole.BACKGROUND), of(SkRole.ACCENT), it) }
            values[role.ordinal] = value
            return value
        }
        return IntArray(SkRole.entries.size) { of(SkRole.entries[it]) }
    }

    private fun load(): IntArray {
        cache?.let { return it }
        val prefs = prefs()
        val loaded = compute(prefs)
        // before the first unlock the file cannot be read: show the defaults, but do not keep them
        if (prefs != null) cache = loaded
        return loaded
    }

    /** The colour [role] has now: what was set for it, else its default */
    operator fun get(role: SkRole): Int = load()[role.ordinal]

    fun isSet(role: SkRole): Boolean = runCatching { prefs()?.contains(role.key) == true }.getOrDefault(false)

    /** Stores [color] for [role]; null puts its default back */
    fun set(
        role: SkRole,
        color: Int?,
    ) {
        prefs()?.edit()?.apply { if (color == null) remove(role.key) else putInt(role.key, color) }?.apply()
        invalidate()
    }

    /** Puts the default of [role] back */
    fun reset(role: SkRole) = set(role, null)

    fun resetAll() {
        prefs()?.edit()?.apply { for (role in SkRole.entries) remove(role.key) }?.apply()
        invalidate()
    }

    /** Puts the default back for every role of [section] */
    fun resetSection(section: SkSection) {
        prefs()?.edit()?.apply { for (role in SkRole.entries) if (role.section == section) remove(role.key) }?.apply()
        invalidate()
    }

    fun byKey(key: String): SkRole? = SkRole.entries.firstOrNull { it.key == key }

    /** The role with that enum name, in any case ("heading", "HEADING") */
    fun byName(name: String): SkRole? = SkRole.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** The roles of [section], in table order */
    fun inSection(section: SkSection): List<SkRole> = SkRole.entries.filter { it.section == section }

    /** What [role] shows while it is not set: its default with the foundation as it is now */
    fun defaultOf(role: SkRole): Int =
        skRoleDefault(role, { this[it] }, ::alpha) { mix(this[SkRole.BACKGROUND], this[SkRole.ACCENT], it) }

    /** The default of [role] on a fresh install, whatever is stored */
    fun factoryDefault(role: SkRole): Int = FACTORY[role.ordinal]

    private val FACTORY: IntArray by lazy { compute(null) }

    /** [color] as a disabled control shows it (38 %) */
    fun disabled(color: Int): Int = alpha(color, 0.38f)

    fun ripple(color: Int): Int = ColorUtils.setAlphaComponent(color, 0x4D)

    fun alpha(
        color: Int,
        fraction: Float,
    ): Int = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * fraction).toInt())

    /** [fraction] of the way from [from] to [to], opaque */
    fun mix(
        from: Int,
        to: Int,
        fraction: Float,
    ): Int = ColorUtils.blendARGB(from, to, fraction) or 0xFF000000.toInt()
}
