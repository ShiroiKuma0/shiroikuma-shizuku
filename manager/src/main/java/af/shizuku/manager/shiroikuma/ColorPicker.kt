package af.shizuku.manager.shiroikuma

import androidx.core.widget.doAfterTextChanged
import android.widget.ScrollView
import android.widget.FrameLayout
import android.widget.EditText
import android.text.InputType
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkInk
import af.shizuku.manager.shiroikuma.chrome.SkPageType

/**
 * The house ARGB colour picker: a row of **one-click prefilled swatches** (every colour previously
 * chosen, seeded with the two primaries), a preview / hex line, and **four A/R/G/B sliders**.
 *
 * With [show]'s `live` on, every move of a slider is applied at once, so the page previews it;
 * Cancel then puts back the colour the dialog opened with. With `live` off — a colour role, whose
 * change rebuilds the screen — the colour is applied on OK only. **Default** puts the colour back
 * to its default and closes the picker.
 *
 * Every colour the picker itself is drawn with is a role; the swatches and the preview show data.
 */
object ColorPicker {
    private const val PREFS = "shiroikuma_color_picker"
    private const val KEY_RECENT = "recent"
    private const val MAX_RECENT = 8

    fun show(
        context: Context,
        title: String,
        initial: Int,
        live: Boolean = true,
        onDefault: (() -> Unit)? = null,
        /** What is coloured, drawn in a colour that is always opaque; null shows the colour itself */
        previewOf: ((Int) -> View)? = null,
        onColor: (Int) -> Unit,
    ) {
        val ink = SkInk.label
        val slider = SkInk.slider
        val frame = SkInk.frame

        var a = if (previewOf != null) 255 else Color.alpha(initial)
        var r = Color.red(initial)
        var g = Color.green(initial)
        var b = Color.blue(initial)

        val sliders = mutableListOf<SeekBar>()
        val values = mutableListOf<TextView>()
        val sample = FrameLayout(context).also { ShiroikumaDialogs.keep(it) }

        // while one control is followed the others do not answer; the hex is not rewritten under the hand that types it
        var following = false
        var typing = false
        val hex =
            EditText(context).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                hint = if (previewOf != null) "#RRGGBB" else "#AARRGGBB"
                isSingleLine = true
                typeface = Typeface.MONOSPACE
            }
        val preview =
            TextView(context).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.MONOSPACE
                minHeight = Pills.dp(context, 52f)
            }
        // the preview shows a colour that is data; its own frame is a role
        ShiroikumaDialogs.keep(preview)

        fun current() = Color.argb(a, r, g, b)

        fun refresh(apply: Boolean) {
            val color = current()
            preview.background =
                GradientDrawable().apply {
                    cornerRadius = Pills.dp(context, 8f).toFloat()
                    setColor(color)
                    setStroke(Pills.dp(context, 1.25f), frame)
                }
            // the hex is read against the colour itself: light ink on a dark or clear colour
            val luminance = 0.299 * r + 0.587 * g + 0.114 * b
            preview.setTextColor(if (luminance < 128 || a < 128) SkInk.label else SkInk.ground)
            preview.text = String.format("#%02X%02X%02X%02X", a, r, g, b)
            if (previewOf != null) {
                sample.removeAllViews()
                sample.addView(previewOf(color), FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            }
            listOf(a, r, g, b).forEachIndexed { i, v -> values.getOrNull(i)?.text = v.toString() }
            if (!typing) {
                following = true
                hex.setText(if (previewOf != null) String.format("#%06X", color and 0xFFFFFF) else String.format("#%08X", color))
                hex.setSelection(hex.length())
                following = false
            }
            if (apply && live) onColor(color)
        }

        fun setFrom(color: Int) {
            if (previewOf == null) a = Color.alpha(color)
            r = Color.red(color)
            g = Color.green(color)
            b = Color.blue(color)
            following = true
            sliders.getOrNull(0)?.progress = a
            sliders.getOrNull(1)?.progress = r
            sliders.getOrNull(2)?.progress = g
            sliders.getOrNull(3)?.progress = b
            following = false
            refresh(apply = true)
        }

        fun channelRow(
            label: String,
            spoken: Int,
            value: Int,
            onChange: (Int) -> Unit,
        ): View {
            val row =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
            row.addView(
                TextView(context).apply {
                    text = label
                    setTextColor(ink)
                    typeface = SkPageType.typeface(context)
                    width = Pills.dp(context, 22f)
                },
            )
            val seek =
                SeekBar(context).apply {
                    max = 255
                    contentDescription = context.getString(spoken)
                    progress = value
                    progressTintList = ColorStateList.valueOf(slider)
                    thumbTintList = ColorStateList.valueOf(slider)
                    progressBackgroundTintList = ColorStateList.valueOf(frame)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnSeekBarChangeListener(
                        object : SeekBar.OnSeekBarChangeListener {
                            override fun onProgressChanged(
                                sb: SeekBar?,
                                p: Int,
                                fromUser: Boolean,
                            ) {
                                if (following) return
                                onChange(p)
                                refresh(apply = true)
                            }

                            override fun onStartTrackingTouch(sb: SeekBar?) {}

                            override fun onStopTrackingTouch(sb: SeekBar?) {}
                        },
                    )
                }
            sliders.add(seek)
            row.addView(seek)
            val number =
                TextView(context).apply {
                    setTextColor(ink)
                    typeface = SkPageType.typeface(context)
                    gravity = Gravity.END
                    width = Pills.dp(context, 32f)
                }
            values.add(number)
            row.addView(number)
            return row
        }

        // One-click prefilled swatches.
        val swatchRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val sizePx = Pills.dp(context, 32f)
        val gap = Pills.dp(context, 6f)
        recent(context).forEach { sw ->
            swatchRow.addView(
                View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply { marginEnd = gap }
                    background =
                        GradientDrawable().apply {
                            setColor(sw)
                            setStroke(Pills.dp(context, 1.25f), frame)
                            cornerRadius = Pills.dp(context, 6f).toFloat()
                        }
                    ShiroikumaDialogs.keep(this)
                    setOnClickListener { setFrom(sw) }
                },
            )
        }

        val pad = Pills.dp(context, 20f)

        fun spaced(
            view: View,
            bottomDp: Int,
        ): View {
            (
                view.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            ).also {
                it.bottomMargin = Pills.dp(context, bottomDp.toFloat())
                view.layoutParams = it
            }
            return view
        }

        hex.doAfterTextChanged {
            if (following) return@doAfterTextChanged
            // half a code is no colour yet: the last whole one stays
            val color = parseHex(it.toString()) ?: return@doAfterTextChanged
            typing = true
            setFrom(color)
            typing = false
        }
        val controls =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                // the hex field is not to open the keyboard by itself
                isFocusableInTouchMode = true
                setPadding(pad, 0, pad, pad / 2)
                if (swatchRow.childCount > 0) addView(spaced(swatchRow, 18))
                val alphaRow = spaced(channelRow("A", R.string.sk_picker_alpha, a) { a = it }, 8)
                if (previewOf == null) addView(alphaRow)
                addView(spaced(channelRow("R", R.string.sk_picker_red, r) { r = it }, 8))
                addView(spaced(channelRow("G", R.string.sk_picker_green, g) { g = it }, 8))
                addView(spaced(channelRow("B", R.string.sk_picker_blue, b) { b = it }, 8))
                addView(hex, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        // what is coloured stays in sight when the controls scroll
        val layout =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val top = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                top.setMargins(pad, pad / 2, pad, Pills.dp(context, 18f))
                addView(if (previewOf != null) sample else preview, top)
                addView(ScrollView(context).apply { addView(controls) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            }
        refresh(apply = false)

        val builder =
            AlertDialog
                .Builder(context, R.style.Theme_Shiroikuma_Dialog)
                .setTitle(title)
                .setView(layout)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val color = current()
                    remember(context, color)
                    onColor(color)
                }.setNegativeButton(android.R.string.cancel) { _, _ -> if (live) onColor(initial) }
                .setOnCancelListener { if (live) onColor(initial) }
        if (onDefault != null) builder.setNeutralButton(R.string.sk_picker_default) { _, _ -> onDefault() }
        builder.show().also { ShiroikumaDialogs.style(it) }
    }

    /** `#RRGGBB` or `#AARRGGBB`, with or without the #; null for anything else */
    internal fun parseHex(text: String): Int? {
        val digits = text.trim().removePrefix("#")
        if (digits.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        return when (digits.length) {
            6 -> digits.toInt(16) or (0xFF shl 24)
            8 -> digits.toLong(16).toInt()
            else -> null
        }
    }

    private fun recent(context: Context): List<Int> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored =
            prefs
                .getString(KEY_RECENT, null)
                ?.split(",")
                ?.mapNotNull { it.toIntOrNull() }
                ?: emptyList()
        // Seeded with the two primaries and the dim gold, so there is always something to one-click.
        val seeds = listOf(SkInk.ground, SkInk.accent, SkInk.note, SkInk.delete)
        return (stored + seeds).distinct().take(MAX_RECENT)
    }

    private fun remember(
        context: Context,
        color: Int,
    ) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cur =
            prefs.getString(KEY_RECENT, null)?.split(",")?.mapNotNull { it.toIntOrNull() }
                ?: emptyList()
        val updated = (listOf(color) + cur).distinct().take(MAX_RECENT)
        prefs.edit().putString(KEY_RECENT, updated.joinToString(",")).apply()
    }
}
