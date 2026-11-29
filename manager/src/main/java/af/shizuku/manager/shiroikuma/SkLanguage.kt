package af.shizuku.manager.shiroikuma

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.LocaleList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkInk
import af.shizuku.manager.shiroikuma.chrome.SkPageType
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import java.util.Locale

/**
 * Fork: the app's own language — the first section of the 白い熊 雫 UI page.
 *
 * There is **one stored value**, upstream's own: the `language` preference of [ShizukuSettings]
 * (`"SYSTEM"` or a tag), which upstream's picker under Settings → Personalization writes too and
 * which travels in the settings backup. Both pickers apply it through
 * [AppCompatDelegate.setApplicationLocales].
 *
 * **The short list is written once, here** ([LISTED]): Japanese and English. Measured against
 * upstream's 2073 strings, no other language the package carries reaches four fifths. The
 * declaration `res/xml/locales_config.xml` holds the same two, and upstream's picker is filtered
 * through [offered]. A language chosen earlier that is not listed stays in force and is shown as
 * the current row.
 */
object SkLanguage {
    private const val SYSTEM = "SYSTEM"

    class Lang(
        /** The tag as stored and applied */
        val tag: String,
        /** The language in its own language */
        val name: String,
        /** The main country, in that language */
        val region: String,
        /** The tag as shown: with the likely country */
        val shownTag: String,
        @DrawableRes val flag: Int,
    )

    /** 日本語 first, then English — the pinned pair. Nothing else is fully or mostly translated. */
    val LISTED: List<Lang> =
        listOf(
            Lang("ja", "日本語", "日本", "ja-JP", R.drawable.sk_flag_jp),
            Lang("en", "English", "United States", "en-US", R.drawable.sk_flag_us),
        )

    /** The chosen tag; empty when the app follows the system */
    fun tag(): String = ShizukuSettings.getRawLanguageTag()?.takeIf { it.isNotEmpty() && it != SYSTEM }.orEmpty()

    private fun listed(tag: String): Lang? = LISTED.firstOrNull { it.tag == tag || it.shownTag == tag }

    /** What the "Language: …" row shows */
    fun currentLabel(context: Context): String {
        val tag = tag()
        if (tag.isEmpty()) return context.getString(R.string.sk_lang_system)
        return listed(tag)?.name ?: displayName(tag)
    }

    private fun displayName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    /**
     * Which entries of upstream's generated locale list its own picker offers: the system entry,
     * the listed languages, and the one chosen now when it is not listed.
     */
    fun offered(
        tags: Array<String>,
        current: String?,
    ): List<Int> = tags.indices.filter { i -> i == 0 || listed(tags[i]) != null || tags[i] == current }

    /** Stores [tag] (empty = follow the system) and applies it at once, for this app only */
    fun set(
        context: Context,
        tag: String,
    ) {
        ShizukuSettings
            .getPreferences()
            ?.edit()
            ?.putString(ShizukuSettings.Keys.KEY_LANGUAGE, tag.ifEmpty { SYSTEM })
            ?.apply()
        val locale = if (tag.isEmpty()) rikka.material.app.LocaleDelegate.systemLocale else Locale.forLanguageTag(tag)
        rikka.material.app.LocaleDelegate.defaultLocale = locale
        AppCompatDelegate.setApplicationLocales(
            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
        )
    }

    /**
     * At every start: the stored choice is told to the system again. From Android 13 through the
     * platform's own LocaleManager, because AppCompat has no live delegate yet in
     * `Application.onCreate`; below that AppCompat keeps the choice in its own store.
     */
    fun reassert(app: Application) {
        val tag = tag()
        if (tag.isEmpty()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val manager = app.getSystemService(LocaleManager::class.java) ?: return
                val wanted = LocaleList.forLanguageTags(tag)
                if (manager.applicationLocales != wanted) manager.applicationLocales = wanted
            } else {
                val wanted = LocaleListCompat.forLanguageTags(tag)
                if (AppCompatDelegate.getApplicationLocales() != wanted) AppCompatDelegate.setApplicationLocales(wanted)
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // The dialog (settled 2026-11-27): the title with the globe; 日本語 and English as two
    // full-width pills that never scroll; one framed box that scrolls by itself, "System default"
    // first; a Cancel pill. The current language is the thick pill with the filled mark.
    // ---------------------------------------------------------------------------------------

    fun showPicker(
        activity: Activity,
        onChanged: () -> Unit,
    ) {
        val context: Context = activity
        val current = tag()
        var dialog: AlertDialog? = null

        fun choose(tag: String) {
            dialog?.dismiss()
            if (tag != current) {
                set(context, tag)
                onChanged()
            }
        }

        fun dp(v: Float) = Pills.dp(context, v)

        val root =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16f), dp(14f), dp(16f), dp(12f))
            }
        // the dialog pass leaves this tree alone: every part of it is dressed here, from the roles
        ShiroikumaDialogs.keep(root)

        root.addView(
            TextView(context).apply {
                setText(R.string.sk_lang_dialog_title)
                setTextColor(SkRoles[SkRole.DIALOG_TITLE])
                setTextSize(TypedValue.COMPLEX_UNIT_SP, SkPageType.headingSp(context))
                setTypeface(SkPageType.typeface(context), Typeface.BOLD)
                gravity = Gravity.CENTER_VERTICAL
                val size = (textSize * 1.25f).toInt()
                setCompoundDrawablesRelative(
                    SkIcons
                        .drawable(context, SkIcons.Icon.GLOBE, SkRoles[SkRole.SECTION_WORDS], size / resources.displayMetrics.density)
                        .apply { setBounds(0, 0, size, size) },
                    null,
                    null,
                    null,
                )
                compoundDrawablePadding = size / 2
                setPadding(dp(2f), 0, 0, dp(12f))
            },
        )

        // the pinned pair, outside the scrolling box
        for (lang in LISTED) {
            val isCurrent = lang.tag == current
            root.addView(
                row(context, lang.name, lang.region, lang.shownTag, flagOf(context, lang.flag), isCurrent).apply {
                    background = Pills.background(context, SkRoles[SkRole.DIALOG_BUTTON_FRAME], main = isCurrent)
                    setOnClickListener { choose(lang.tag) }
                    layoutParams =
                        LinearLayout
                            .LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                            .apply { bottomMargin = dp(8f) }
                },
            )
        }

        // one framed box that scrolls by itself: "System default" first, then whatever else applies
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val systemCurrent = current.isEmpty()
        box.addView(
            row(context, context.getString(R.string.sk_lang_system), null, null, globe(context), systemCurrent).apply {
                if (systemCurrent) background = Pills.background(context, SkRoles[SkRole.DIALOG_BUTTON_FRAME], main = true)
                setOnClickListener { choose("") }
            },
        )
        // a language chosen earlier that is no longer listed stays in force, and is shown
        if (current.isNotEmpty() && listed(current) == null) {
            val locale = Locale.forLanguageTag(current)
            box.addView(
                row(
                    context,
                    displayName(current),
                    locale.getDisplayCountry(locale).takeIf { it.isNotEmpty() },
                    current,
                    globe(context),
                    true,
                ).apply {
                    background = Pills.background(context, SkRoles[SkRole.DIALOG_BUTTON_FRAME], main = true)
                    setOnClickListener { choose(current) }
                },
            )
        }
        val scroll =
            ScrollView(context).apply {
                addView(box)
                setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
                background =
                    GradientDrawable().apply {
                        cornerRadius = dp(12f).toFloat()
                        setStroke(maxOf(1, dp(1f)), SkRoles[SkRole.DIALOG_FRAME])
                    }
                layoutParams =
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
        root.addView(scroll)

        root.addView(
            Pills.button(context, context.getString(android.R.string.cancel), color = SkRoles[SkRole.DIALOG_BUTTON_FRAME]) { dialog?.dismiss() }.apply {
                typeface = SkPageType.typeface(context)
                layoutParams =
                    LinearLayout
                        .LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply {
                            topMargin = dp(12f)
                            gravity = Gravity.END
                        }
            },
        )

        dialog =
            AlertDialog
                .Builder(context, R.style.Theme_Shiroikuma_Dialog)
                .setView(root)
                .show()
                .also { ShiroikumaDialogs.style(it) }
    }

    private fun flagOf(
        context: Context,
        @DrawableRes res: Int,
    ): Drawable? = androidx.core.content.ContextCompat.getDrawable(context, res)

    private fun globe(context: Context): Drawable = SkIcons.drawable(context, SkIcons.Icon.GLOBE, SkRoles[SkRole.SECTION_WORDS], 26f)

    /** mark · flag · name over country · tag */
    private fun row(
        context: Context,
        name: String,
        region: String?,
        shownTag: String?,
        flag: Drawable?,
        current: Boolean,
    ): LinearLayout {
        fun dp(v: Float) = Pills.dp(context, v)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            addView(
                View(context).apply {
                    background = mark(context, current)
                    layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f))
                },
            )
            addView(
                ImageView(context).apply {
                    setImageDrawable(flag)
                    layoutParams = LinearLayout.LayoutParams(dp(28f), dp(26f)).apply { marginStart = dp(12f) }
                },
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12f) }
                    addView(
                        TextView(context).apply {
                            text = name
                            setTextColor(SkRoles[SkRole.DIALOG_TEXT])
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, SkPageType.labelSp(context))
                            setTypeface(SkPageType.typeface(context), if (current) Typeface.BOLD else Typeface.NORMAL)
                        },
                    )
                    if (!region.isNullOrEmpty()) {
                        addView(
                            TextView(context).apply {
                                text = region
                                setTextColor(SkInk.note)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, SkPageType.noteSp(context))
                                typeface = SkPageType.typeface(context)
                            },
                        )
                    }
                },
            )
            if (!shownTag.isNullOrEmpty()) {
                addView(
                    TextView(context).apply {
                        text = shownTag
                        setTextColor(SkInk.note)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, SkPageType.noteSp(context))
                        typeface = Typeface.MONOSPACE
                        gravity = Gravity.END
                    },
                )
            }
        }
    }

    /** The selection mark: a ring, in the accent with a dot when chosen, in the dim yellow when not */
    private fun mark(
        context: Context,
        chosen: Boolean,
    ): Drawable {
        val color = if (chosen) SkRoles[SkRole.DIALOG_MARK] else SkRoles[SkRole.MARK_OFF]
        val ring =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(Pills.dp(context, 2f), color)
            }
        if (!chosen) return ring
        val dot =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
        return LayerDrawable(arrayOf(ring, dot)).apply {
            val inset = Pills.dp(context, 5f)
            setLayerInset(1, inset, inset, inset, inset)
        }
    }
}
