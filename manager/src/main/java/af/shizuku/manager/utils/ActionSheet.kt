package af.shizuku.manager.utils

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkRole // FORK
import af.shizuku.manager.shiroikuma.chrome.SkRoles // FORK
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors

/**
 * Material 3 Expressive action menu shown as a bottom sheet: a header (icon, title, subtitle) and one row per
 * action with an icon pill. Destructive actions use the error container. Replaces plain list dialogs.
 */
object ActionSheet {
    class Action(
        val label: String,
        @DrawableRes val icon: Int,
        val destructive: Boolean = false,
        val onClick: () -> Unit,
    )

    fun show(
        context: Context,
        title: String,
        subtitle: String? = null,
        headerIcon: Drawable? = null,
        actions: List<Action>,
    ): BottomSheetDialog {
        val dialog = BottomSheetDialog(context)
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt() }
        val root =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(24))
            }

        // Header
        root.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(16))
                if (headerIcon != null) {
                    addView(ImageView(context).apply { setImageDrawable(headerIcon) }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(16) })
                }
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(
                            TextView(context).apply {
                                text = title
                                setTextAppearance(context.theme.resolveStyle(com.google.android.material.R.attr.textAppearanceTitleLarge))
                                maxLines = 1
                                ellipsize = android.text.TextUtils.TruncateAt.END
                            },
                        )
                        if (subtitle != null) {
                            addView(
                                TextView(context).apply {
                                    text = subtitle
                                    setTextAppearance(context.theme.resolveStyle(com.google.android.material.R.attr.textAppearanceBodyMedium))
                                    setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                                    maxLines = 1
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                },
                            )
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            },
        )

        actions.forEach { a ->
            root.addView(
                row(context, a, dp) {
                    dialog.dismiss()
                    a.onClick()
                },
            )
        }
        dialog.setContentView(root)
        dialog.show()
        // FORK: the house sheet — black panel with the major border (black-yellow-theme).
        af.shizuku.manager.shiroikuma.ShiroikumaDialogs
            .styleSheet(dialog)
        return dialog
    }

    /**
     * FORK: every action row is an outlined pill spanning the full width, its icon inside at the
     * left (the black-yellow-theme menu rule) — never upstream's filled icon pill. A destructive
     * action is red throughout.
     */
    private fun row(
        context: Context,
        a: Action,
        dp: (Int) -> Int,
        onClick: () -> Unit,
    ): View {
        val color = SkRoles[if (a.destructive) SkRole.DELETE else SkRole.PILL_FRAME]
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background =
                af.shizuku.manager.shiroikuma.chrome.Pills
                    .background(context, color)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            addView(
                ImageView(context).apply {
                    setImageDrawable(ContextCompat.getDrawable(context, a.icon))
                    imageTintList =
                        android.content.res.ColorStateList
                            .valueOf(color)
                },
                LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(12) },
            )
            addView(
                TextView(context).apply {
                    text = a.label
                    setTextColor(color)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            layoutParams =
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }
        }
    }

    private fun android.content.res.Resources.Theme.resolveStyle(attr: Int): Int {
        val tv = TypedValue()
        resolveAttribute(attr, tv, true)
        return tv.data
    }
}
