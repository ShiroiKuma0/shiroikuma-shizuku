package af.shizuku.manager.shiroikuma

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.chrome.SkWidgets
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout

/**
 * The black-yellow look of every dialog in the app: a framed panel on the dialog ground, every
 * button an outlined pill — the dialog's main action (its positive button) 3 dp and bold, every
 * other 1.25 dp, one that deletes red — and all text in the dialog's colour roles. Nothing is
 * filled and no text is blue, grey or white.
 *
 * The app raises dialogs from some forty files, so the look is not applied per call site. Three
 * paths lead here, and they agree with each other:
 *  - the theme's view inflater ([ShiroikumaViewInflater]) hands over every view it creates for a
 *    dialog ([onViewCreated]); the view is styled at once and, when it reaches its window,
 *    triggers one pass over the whole dialog;
 *  - [installGlobalStyling] styles every `DialogFragment` as it starts;
 *  - a call site may ask for it directly with [style] or `showHouse()`.
 *
 * Every colour is a role of the section "Dialogs"; the width of the panel's frame and its corner
 * are the page's border and corner sliders.
 */
object ShiroikumaDialogs {
    /** The dialog colour roles, read once per styled view tree */
    data class Roles(
        val ground: Int,
        val frame: Int,
        val title: Int,
        val text: Int,
        val buttonText: Int,
        val buttonFrame: Int,
        val mark: Int,
        val delete: Int,
    )

    @Suppress("UNUSED_PARAMETER")
    fun roles(context: Context): Roles =
        Roles(
            ground = SkRoles[SkRole.DIALOG_GROUND],
            frame = SkRoles[SkRole.DIALOG_FRAME],
            title = SkRoles[SkRole.DIALOG_TITLE],
            text = SkRoles[SkRole.DIALOG_TEXT],
            buttonText = SkRoles[SkRole.DIALOG_BUTTON_TEXT],
            buttonFrame = SkRoles[SkRole.DIALOG_BUTTON_FRAME],
            mark = SkRoles[SkRole.DIALOG_MARK],
            delete = SkRoles[SkRole.DIALOG_DELETE],
        )

    /**
     * Style **every** `DialogFragment` in the app automatically.
     *
     * `MaterialAlertDialogBuilder` installs its own `MaterialShapeDrawable` window background
     * during `show()`, overriding whatever the dialog theme names, and Material exposes no
     * stroke attribute — so the frame can only be applied once the dialog exists. This hooks the
     * fragment lifecycle once and styles any `DialogFragment` as it starts; a bottom sheet
     * fragment gets the sheet look instead.
     *
     * Call once from `ShizukuApplication.onCreate`.
     */
    fun installGlobalStyling(app: android.app.Application) {
        app.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, bundle: android.os.Bundle?) {
                val fm = (activity as? androidx.fragment.app.FragmentActivity)?.supportFragmentManager
                    ?: return
                fm.registerFragmentLifecycleCallbacks(
                    object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                        override fun onFragmentStarted(
                            fm: androidx.fragment.app.FragmentManager,
                            f: androidx.fragment.app.Fragment
                        ) = styleFragment(f)

                        // Also on resume: some fragments swap the dialog's content (and its
                        // background) in their own onStart.
                        override fun onFragmentResumed(
                            fm: androidx.fragment.app.FragmentManager,
                            f: androidx.fragment.app.Fragment
                        ) = styleFragment(f)
                    },
                    /* recursive = */ true
                )
            }

            override fun onActivityStarted(activity: android.app.Activity) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, out: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
    }

    private fun styleFragment(f: androidx.fragment.app.Fragment) {
        val dialog = (f as? androidx.fragment.app.DialogFragment)?.dialog ?: return
        runCatching {
            if (dialog is com.google.android.material.bottomsheet.BottomSheetDialog) styleSheet(dialog) else style(dialog)
        }
    }

    /**
     * Give an already-shown dialog its look: the framed panel, pill buttons, role-coloured text.
     *
     * Must run **after** the dialog is shown — the window background Material installs during
     * `show()` is replaced here. Safe to call again: a button marked with [markDestructive]
     * keeps its red across every pass.
     */
    fun style(dialog: Dialog) {
        if (dialog is com.google.android.material.bottomsheet.BottomSheetDialog) {
            styleSheet(dialog)
            return
        }
        val context = dialog.context
        val r = roles(context)
        val decor = dialog.window?.decorView
        // a dialog that draws its own panel said so with keepOwnChrome
        if (decor?.getTag(R.id.tag_sk_dialog_keep) != null) return
        dialog.window?.setBackgroundDrawable(panel(context, r))
        decor?.let {
            it.setTag(R.id.tag_sk_dialog_styled, true)
            styleTree(it, r)
        }
    }

    /**
     * The look of a **bottom sheet**: the sheet container, not the window, is the surface —
     * sheet ground, the major frame, and the top corners only, because a sheet stands flush on
     * the bottom edge.
     *
     * Call after `show()`; the container does not exist before. Sheets inflated through the
     * theme's view inflater get the same panel by themselves.
     */
    fun styleSheet(dialog: com.google.android.material.bottomsheet.BottomSheetDialog) {
        // Material fills the window with an opaque surface behind the sheet; left in place it
        // shows as a band under the frame.
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
        SkWidgets.sheetPanel(sheet)
    }

    /** A dialog that draws its own panel opts out of the window pass */
    fun keepOwnChrome(dialog: Dialog) {
        dialog.window?.decorView?.setTag(R.id.tag_sk_dialog_keep, true)
    }

    /** A view (and everything under it) that keeps the colours its owner gave it */
    fun keep(view: View) = view.setTag(R.id.tag_sk_dialog_keep, true)

    /**
     * Mark one of a dialog's buttons as the destructive choice: red label, red frame.
     *
     * Call after `showHouse()`. Pair it with putting the destructive action in the **negative**
     * slot and Cancel in the positive one — Android has no OS-level default button, so position
     * plus colour is the whole of what makes the safe option the obvious one. The red pill is
     * then the thin one and Cancel the thick one.
     */
    fun markDestructive(dialog: Dialog, which: Int) {
        val button = (dialog as? AlertDialog)?.getButton(which) ?: return
        button.setTag(DESTRUCTIVE_TAG, true)
        style(dialog)
    }

    private val DESTRUCTIVE_TAG = R.id.tag_sk_destructive

    // ---- the inflater's path ---------------------------------------------------------------

    private fun isDialogContext(context: Context): Boolean {
        val tv = TypedValue()
        return context.theme.resolveAttribute(android.R.attr.windowIsFloating, tv, true) && tv.data != 0
    }

    /**
     * Entry point of [ShiroikumaViewInflater]: [view] was just created from a layout. Returns
     * whether it belongs to a dialog and was taken care of here.
     */
    fun onViewCreated(view: View): Boolean {
        if (!isDialogContext(view.context)) return false
        styleView(view, roles(view.context))
        view.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    styleWindowOnce(v.rootView)
                    // a bar button's label is only known once the dialog is built
                    if (v is Button) styleView(v, roles(v.context))
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            },
        )
        return true
    }

    private fun styleWindowOnce(root: View) {
        if (root.getTag(R.id.tag_sk_dialog_styled) != null || root.getTag(R.id.tag_sk_dialog_keep) != null) return
        // only a dialog's own window: an activity's is TYPE_BASE_APPLICATION
        val type = (root.layoutParams as? WindowManager.LayoutParams)?.type ?: return
        if (type != WindowManager.LayoutParams.TYPE_APPLICATION) return
        root.setTag(R.id.tag_sk_dialog_styled, true)
        val r = roles(root.context)
        root.background = panel(root.context, r)
        styleTree(root, r)
    }

    /**
     * The dialog panel: the ground and its frame, inset from the screen edge. Replacing
     * Material's own drawable drops the inset it carried; without one the panel would bleed to
     * the screen edges with its frame flush against them.
     */
    fun panel(
        context: Context,
        r: Roles = roles(context),
    ): InsetDrawable {
        val density = context.resources.displayMetrics.density
        val border = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_BORDER_WIDTH).coerceAtLeast(1)
        val radius = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_CORNER_RADIUS)
        val box =
            GradientDrawable().apply {
                setColor(r.ground)
                cornerRadius = radius * density
                setStroke((border * density).toInt().coerceAtLeast(1), r.frame)
            }
        val inset = (16 * density).toInt()
        return InsetDrawable(box, inset, inset, inset, inset)
    }

    private fun styleTree(
        view: View,
        r: Roles,
    ) {
        if (view.getTag(R.id.tag_sk_dialog_keep) != null) return
        styleView(view, r)
        if (view !is ViewGroup) return
        when (view) {
            is RecyclerView ->
                if (view.getTag(R.id.tag_sk_widget_generation) == null) {
                    view.setTag(R.id.tag_sk_widget_generation, true)
                    view.addOnChildAttachStateChangeListener(
                        object : RecyclerView.OnChildAttachStateChangeListener {
                            override fun onChildViewAttachedToWindow(child: View) = styleTree(child, roles(child.context))

                            override fun onChildViewDetachedFromWindow(child: View) = Unit
                        },
                    )
                }
            is AbsListView ->
                view.setOnHierarchyChangeListener(
                    object : ViewGroup.OnHierarchyChangeListener {
                        override fun onChildViewAdded(
                            parent: View?,
                            child: View?,
                        ) {
                            child?.let { styleTree(it, roles(it.context)) }
                        }

                        override fun onChildViewRemoved(
                            parent: View?,
                            child: View?,
                        ) = Unit
                    },
                )
            else -> Unit
        }
        for (i in 0 until view.childCount) styleTree(view.getChildAt(i), r)
    }

    private fun styleView(
        view: View,
        r: Roles,
    ) {
        if (view.getTag(R.id.tag_sk_dialog_keep) != null) return
        when (view) {
            is TextInputLayout -> {
                val dim = ColorStateList.valueOf(dim(r.text, r.ground))
                view.defaultHintTextColor = dim
                view.hintTextColor = ColorStateList.valueOf(r.text)
                view.setBoxStrokeColorStateList(SkWidgets.stateful(r.frame))
                view.setHelperTextColor(dim)
                view.counterTextColor = dim
                view.setEndIconTintList(ColorStateList.valueOf(r.text))
            }
            // a switch is not a selection mark; it is the outlined switch here as everywhere
            is SwitchCompat -> {
                view.setTextColor(r.text)
                SkWidgets.switch(view)
            }
            is CompoundButton -> {
                view.setTextColor(r.text)
                view.buttonTintList = SkWidgets.stateful(r.mark)
            }
            is Button -> styleButton(view, r)
            is CheckedTextView -> {
                view.setTextColor(r.text)
                view.checkMarkTintList = ColorStateList.valueOf(r.mark)
            }
            is EditText -> {
                view.setTextColor(r.text)
                view.setHintTextColor(dim(r.text, r.ground))
                if (view.parent?.parent !is TextInputLayout) {
                    ViewCompat.setBackgroundTintList(view, ColorStateList.valueOf(r.frame))
                }
            }
            is TextView -> {
                // The dialog's own title, message and list rows take the dialog roles. Text in a
                // custom content view keeps what its layout or its owner gave it — a status line
                // that is red is saying something with the red.
                when (view.id) {
                    androidx.appcompat.R.id.alertTitle, android.R.id.title -> view.setTextColor(r.title)
                    android.R.id.message, android.R.id.text1, android.R.id.text2 -> view.setTextColor(r.text)
                }
                view.setLinkTextColor(r.buttonText)
            }
            is ProgressBar -> {
                view.indeterminateTintList = ColorStateList.valueOf(r.frame)
                view.progressTintList = ColorStateList.valueOf(r.frame)
                if (view is SeekBar) view.thumbTintList = ColorStateList.valueOf(r.frame)
            }
            else -> Unit
        }
    }

    /**
     * An outlined pill: 3 dp and bold for the dialog's main action (its positive button, or a
     * button upstream drew filled), 1.25 dp for every other; red frame and label where the
     * button deletes. Never filled.
     */
    private fun styleButton(
        button: Button,
        r: Roles,
    ) {
        val context = button.context
        val inBar = button.id == android.R.id.button1 || button.id == android.R.id.button2 || button.id == android.R.id.button3
        if (button is MaterialButton && !inBar) {
            // a glyph, or a segment of a choice group, inside a dialog's own content
            if ((button.text.isNullOrEmpty() && button.icon != null) || button.isCheckable) {
                SkWidgets.whenAttached(button) { SkWidgets.button(button, SkWidgets.isFilled(button)) }
                return
            }
        }
        val main = button.id == android.R.id.button1 || (!inBar && SkWidgets.isFilled(button))
        val deletes = button.getTag(DESTRUCTIVE_TAG) == true || SkWidgets.isDeleteLabel(context, button.text)
        val label = if (deletes) r.delete else r.buttonText
        val frame = if (deletes) r.delete else r.buttonFrame
        val strokePx = maxOf(1, Pills.dp(context, if (main) Pills.MAIN_DP else Pills.REGULAR_DP))
        val ripple = ColorStateList.valueOf(SkRoles.ripple(label))

        button.setTextColor(SkWidgets.stateful(label))
        button.isAllCaps = false
        // weight alone tells the main action from the others
        button.setTypeface(Typeface.create(button.typeface, Typeface.NORMAL), if (main) Typeface.BOLD else Typeface.NORMAL)
        button.stateListAnimator = null
        if (button is MaterialButton) {
            button.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            button.strokeColor = SkWidgets.stateful(frame)
            button.strokeWidth = strokePx
            button.cornerRadius = Pills.dp(context, 100f)
            button.rippleColor = ripple
            button.iconTint = SkWidgets.stateful(label)
            button.elevation = 0f
        } else {
            button.background = Pills.background(context, frame, main)
        }
        val side = Pills.dp(context, 16f)
        if (button.paddingStart < side) {
            button.setPaddingRelative(side, button.paddingTop, side, button.paddingBottom)
        }
        button.minWidth = 0
        // the buttons of a dialog's bar touch each other
        if (inBar) {
            (button.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                val gap = Pills.dp(context, 4f)
                if (it.marginStart < gap) {
                    it.marginStart = gap
                    it.marginEnd = gap
                    button.layoutParams = it
                }
            }
        }
    }

    /** A quieter form of [color] for hints: 55 % of the way from the ground to it, opaque */
    private fun dim(
        color: Int,
        ground: Int,
    ): Int = SkRoles.mix(ground, color, 0.55f)

    // ---- the two dialogs this layer raises itself --------------------------------------------

    /**
     * The house OK dialog — one main pill.
     * [onOk] fires when OK is pressed **or** the dialog is dismissed any other way, so callers that
     * close a chain behind it (see the export flow) always get their callback exactly once.
     */
    fun ok(
        context: Context,
        title: String,
        message: String,
        okLabel: String? = null,
        onOk: (() -> Unit)? = null
    ) {
        var fired = false
        fun once() {
            if (!fired) {
                fired = true
                onOk?.invoke()
            }
        }
        AlertDialog.Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(okLabel ?: context.getString(android.R.string.ok)) { _, _ -> once() }
            .setOnDismissListener { once() }
            .show()
            .also { style(it) }
    }

    /** A two-button house dialog (used by the import result: "Restart now" / "Later"). */
    fun choice(
        context: Context,
        title: String,
        message: String,
        positive: String,
        negative: String,
        onPositive: () -> Unit,
        onNegative: () -> Unit
    ) {
        var handled = false
        AlertDialog.Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(positive) { _, _ -> if (!handled) { handled = true; onPositive() } }
            .setNegativeButton(negative) { _, _ -> if (!handled) { handled = true; onNegative() } }
            .show()
            .also { style(it) }
    }
}

/**
 * Show a Material dialog with the house look — framed panel, pill buttons.
 *
 * Kept for the call sites that use it. Every dialog whose views come through the theme's view
 * inflater gets the same look by itself (see [ShiroikumaDialogs]); this applies it at once
 * instead of at the dialog's first layout, and is what [ShiroikumaDialogs.markDestructive]
 * expects to have run.
 */
fun com.google.android.material.dialog.MaterialAlertDialogBuilder.showHouse():
    androidx.appcompat.app.AlertDialog = show().also { ShiroikumaDialogs.style(it) }
