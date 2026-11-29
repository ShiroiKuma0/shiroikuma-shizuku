package af.shizuku.manager.policy

import android.content.Context
import android.content.DialogInterface
import android.widget.Toast
import af.shizuku.manager.R
import af.shizuku.manager.admin.DeviceOwnerHelper
import af.shizuku.manager.shiroikuma.ShiroikumaDialogs
import af.shizuku.manager.shiroikuma.ShiroikumaToast
import af.shizuku.manager.shiroikuma.showHouse
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Authorizing a sister app, as UI that belongs to no particular screen.
 *
 * Both halves of the grant move together here — [PolicyAllowlist] and
 * [DeviceOwnerHelper.delegate] — because an app holding one without the other fails in ways that
 * look like a bug in the app rather than a half-finished switch.
 *
 * Context-only, so the home card's Device Owner section and the settings section drive the same
 * code. A second copy would eventually disagree about whether it verifies the delegation.
 */
object DevicePolicyGrantUi {

    /** Pick an app from the tile grid, then open its grant sheet. */
    fun authorizeAnotherApp(
        context: Context,
        scope: CoroutineScope,
        onChanged: () -> Unit
    ) {
        AppTilePicker.show(context, scope, context.getString(af.shizuku.manager.R.string.policy_authorize_title)) { pkg ->
            showAppSheet(context, pkg, scope, onChanged)
        }
    }

    /**
     * The per-app sheet: what the powers buy, what the platform actually reports back, and one
     * action that moves both halves.
     *
     * Granting sits in the **negative** slot painted red with Cancel in the positive one — the same
     * asymmetry `DeviceOwnerHelper.confirmAndClear` uses, for the same reason: this hands another
     * process the ability to fix permissions and suspend apps in ways the user cannot undo from
     * Settings.
     */
    fun showAppSheet(
        context: Context,
        pkg: String,
        scope: CoroutineScope,
        onChanged: () -> Unit
    ) {
        val authorized = PolicyAllowlist.allows(pkg)
        val scopes = DeviceOwnerHelper.delegatedScopes(context, pkg)
        val name = label(context, pkg)

        if (!authorized) {
            val body = context.getString(R.string.sk_policy_allow_message, name, pkg)
            val dialog = MaterialAlertDialogBuilder(context)
                .setTitle(R.string.sk_policy_allow_title)
                .setMessage(body)
                .setPositiveButton(android.R.string.cancel, null)
                .setNegativeButton(R.string.sk_policy_allow) { _, _ -> grant(context, pkg, onChanged) }
                .showHouse()
            ShiroikumaDialogs.markDestructive(dialog, DialogInterface.BUTTON_NEGATIVE)
            return
        }

        val body = buildString {
            append(context.getString(R.string.sk_policy_sheet_holds, name, pkg)).append("\n\n")
            append(context.getString(R.string.sk_policy_sheet_scopes_heading)).append("\n")
            if (scopes.isEmpty()) {
                append("  ").append(context.getString(R.string.sk_policy_sheet_scopes_none)).append("\n")
            } else {
                scopes.forEach { append("  • $it\n") }
            }
            append("\n")
            append(context.getString(R.string.sk_policy_sheet_api, "content://${context.packageName}.policy"))
            append("\n\n")
            append(context.getString(R.string.sk_policy_sheet_revoke_note))
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(name)
            .setMessage(body)
            .setPositiveButton(R.string.sk_policy_close, null)
            .setNegativeButton(R.string.sk_policy_revoke) { _, _ -> revoke(context, pkg, scope, onChanged) }
            .showHouse()
        ShiroikumaDialogs.markDestructive(dialog, DialogInterface.BUTTON_NEGATIVE)
    }

    fun grant(context: Context, pkg: String, onChanged: () -> Unit) {
        PolicyAllowlist.add(pkg)
        val delegated = DeviceOwnerHelper.delegate(context, pkg)
        onChanged()
        if (delegated) {
            ShiroikumaToast.show(context, context.getString(R.string.sk_policy_authorized_toast, pkg), Toast.LENGTH_SHORT)
        } else {
            // The policy API half still works — say so, rather than reporting a flat failure.
            ShiroikumaDialogs.ok(
                context,
                context.getString(R.string.sk_policy_delegation_refused_title),
                context.getString(R.string.sk_policy_delegation_refused_message, pkg),
            )
        }
    }

    /**
     * Revoke, and offer to clear that package's locks in the same breath.
     *
     * The offer is the point. Revoking only stops *future* calls: every permission the app already
     * policy-fixed and every package it suspended stays exactly as it was, stored under 白い熊 雫's
     * admin. Sending 白い熊 to find the recovery action later means the locks stay live in the gap,
     * with the app that set them no longer able to explain or release them.
     */
    fun revoke(context: Context, pkg: String, scope: CoroutineScope, onChanged: () -> Unit) {
        PolicyAllowlist.remove(pkg)
        DeviceOwnerHelper.undelegate(context, pkg)
        onChanged()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.sk_policy_revoked_title)
            .setMessage(context.getString(R.string.sk_policy_revoked_message, pkg))
            .setPositiveButton(R.string.sk_policy_leave_locks, null)
            .setNegativeButton(R.string.sk_policy_clear_locks_app) { _, _ ->
                confirmClearLocks(context, pkg, scope, onChanged)
            }
            .showHouse()
    }

    /**
     * The escape hatch, for one package or — with a null [pkg] — for everything.
     *
     * Shared by the per-app sheet and the Settings row so both describe the same operation in the
     * same words; the device-wide items are named only in the all-packages form, because that is
     * the only form that touches them.
     */
    fun confirmClearLocks(
        context: Context,
        pkg: String?,
        scope: CoroutineScope,
        onChanged: () -> Unit
    ) {
        val scopeLabel = pkg ?: context.getString(R.string.sk_policy_every_app)
        val body = buildString {
            append(context.getString(R.string.sk_policy_clear_message_intro, scopeLabel)).append("\n\n")
            if (pkg == null) {
                append(context.getString(R.string.sk_policy_clear_message_device_wide)).append("\n\n")
            }
            append(context.getString(R.string.sk_policy_clear_message_outro))
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.sk_policy_clear_title)
            .setMessage(body)
            .setPositiveButton(android.R.string.cancel, null)
            .setNegativeButton(R.string.sk_policy_clear) { _, _ -> runClearLocks(context, pkg, scope, onChanged) }
            .showHouse()
    }

    private fun runClearLocks(
        context: Context,
        pkg: String?,
        scope: CoroutineScope,
        onChanged: () -> Unit
    ) {
        ShiroikumaToast.show(context, context.getString(R.string.sk_policy_clearing), Toast.LENGTH_SHORT)
        scope.launch {
            val steps = withContext(Dispatchers.IO) { DevicePolicyApi.clearAllLocks(context, pkg) }
            onChanged()
            // A silent "done" would be the worst possible lie here: this is what someone runs when
            // they are already stuck, so every step reports for itself.
            val body = steps.joinToString("\n") { step ->
                "${if (step.ok) "✓" else "✗"} ${step.name}" + (step.detail?.let { " — $it" } ?: "")
            }
            ShiroikumaDialogs.ok(
                context,
                context.getString(
                    if (steps.all { it.ok }) R.string.sk_policy_cleared_title else R.string.sk_policy_cleared_failures_title,
                ),
                body
            )
        }
    }

    /**
     * The list of apps that currently hold powers, as a way *in* to revoking.
     *
     * Without this, un-authorizing is only reachable by tapping "Authorize an app" and picking one
     * that is already authorized — which works, but nobody would look for it there.
     */
    fun showAuthorizedApps(context: Context, scope: CoroutineScope, onChanged: () -> Unit) {
        val packages = PolicyAllowlist.packages().toList().sorted()
        if (packages.isEmpty()) {
            ShiroikumaDialogs.ok(
                context,
                context.getString(R.string.sk_policy_none_authorized_title),
                context.getString(
                    R.string.sk_policy_none_authorized_message,
                    context.getString(R.string.policy_authorize_title),
                ),
            )
            return
        }
        val labels = packages.map { "${label(context, it)}\n$it" }.toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.policy_authorized_title)
            .setItems(labels) { _, which ->
                showAppSheet(context, packages[which], scope, onChanged)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showHouse()
    }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Throwable) {
        pkg
    }
}
