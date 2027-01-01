package af.shizuku.manager.shiroikuma.files

import android.app.KeyguardManager
import android.content.Intent
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle

/**
 * Asks for the access to all files when the app is started by hand and does not have it (白い熊, 2026-12-31, for all apps): once
 * per start, every time, over the first screen. It waits until nothing else stands over that screen — What's New, a report, a
 * page of the system — and comes right after it. A tile, a widget, a notification or the automation never bring it.
 */
class SkFileAccess(private val activity: FragmentActivity) {
    private var due = false

    /** The screen is up, and what it shows by itself at a start is on its way */
    fun started(restored: Boolean) {
        due = !restored && SkFiles.askable && !SkFiles.allowed && byHand(activity.intent)
        look()
    }

    /** To be called when the window of the screen gets the focus: with a dialog over it, it has none */
    fun look() {
        if (!due) return
        activity.window.decorView.postDelayed(::ask, WAIT)
    }

    private fun ask() {
        if (!due || !activity.hasWindowFocus() || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (activity.supportFragmentManager.fragments.any { it is DialogFragment }) return
        if (activity.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        due = false
        if (!SkFiles.allowed) activity.startActivity(SkFileDialogActivity.asking(activity))
    }

    companion object {
        /** On the intent by which the first-run pages open the home screen: still the same start by hand */
        const val EXTRA_AFTER_FIRST_RUN = "sk_after_first_run"

        /** A dialog that is on its way takes the focus within this time */
        private const val WAIT = 500L

        internal fun byHand(intent: Intent?): Boolean = intent != null &&
            (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) || intent.getBooleanExtra(EXTRA_AFTER_FIRST_RUN, false))
    }
}
