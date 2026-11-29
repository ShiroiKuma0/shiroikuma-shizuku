package af.shizuku.manager.settings

import android.content.Context
import android.content.DialogInterface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import af.shizuku.manager.R
import af.shizuku.manager.admin.DeviceOwnerHelper
import af.shizuku.manager.policy.AccessibilityBlocklist
import af.shizuku.manager.policy.DevicePolicyApi
import af.shizuku.manager.policy.DevicePolicyGrantUi
import af.shizuku.manager.policy.PolicyAllowlist
import af.shizuku.manager.shiroikuma.ShiroikumaDialogs
import af.shizuku.manager.shiroikuma.ShiroikumaToast
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import af.shizuku.manager.shiroikuma.showHouse
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The "Device policy powers" section — the single place where 白い熊 hands a sister app the parts of
 * Device Owner it needs, and the single place to take them back.
 *
 * It carries **both** halves of the hand-off, because from 白い熊's side they are one decision:
 * flipping a package on delegates the `DELEGATION_*` scopes *and* adds it to the policy-API
 * allowlist. Splitting them into two switches would let the two drift apart, and an app holding one
 * without the other fails in ways that look like a bug in the app.
 *
 * ⛔ **Everything here is hard to undo.** Only this app can reverse any of it — not Settings, not
 * the affected app, not `adb`; `dpm` has no command for these either. That is what makes a lock a
 * lock, and it is why every dangerous row carries a red 危険 tag *before* the dialog is opened, and
 * why *Clear all device-policy locks* sits at the bottom as a recovery action rather than a
 * footnote.
 *
 * Lives in its own file rather than inside `ShizukuPlusSettingsFragment` so an upstream rebase
 * touches one call line instead of four hundred lines of fork code.
 */
object DevicePolicyPowersSection {

    private const val KEY_CATEGORY = "category_device_policy_powers"
    private const val KEY_STATUS = "policy_status"
    private const val KEY_ACCESSIBILITY = "policy_accessibility"
    private const val KEY_RESTRICTIONS = "policy_user_restriction"
    private const val KEY_VPN = "policy_always_on_vpn"
    private const val KEY_CAMERA = "policy_camera_disabled"
    private const val KEY_CLEAR = "policy_clear_all_locks"

    /** Per-app rows start here; the static rows sit at 1 and 100+ so they never collide. */
    private const val APP_ROW_ORDER_BASE = 10

    fun attach(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return

        fragment.findPreference<Preference>(KEY_ACCESSIBILITY)?.setOnPreferenceClickListener {
            confirmThenAccessibility(fragment); true
        }
        fragment.findPreference<Preference>(KEY_RESTRICTIONS)?.setOnPreferenceClickListener {
            confirmThenRestrictions(fragment); true
        }
        fragment.findPreference<Preference>(KEY_VPN)?.setOnPreferenceClickListener {
            confirmThenVpn(fragment); true
        }
        fragment.findPreference<Preference>(KEY_CLEAR)?.setOnPreferenceClickListener {
            DevicePolicyGrantUi.confirmClearLocks(
                ctx, null, fragment.lifecycleScope
            ) { refresh(fragment) }
            true
        }
        fragment.findPreference<SwitchPreferenceCompat>(KEY_CAMERA)
            ?.setOnPreferenceChangeListener { pref, newValue ->
                val enabled = newValue as? Boolean ?: false
                val result = DevicePolicyApi.setCameraDisabled(ctx, enabled)
                if (result.ok) {
                    ShiroikumaToast.show(
                        ctx,
                        ctx.getString(if (enabled) R.string.sk_policy_camera_disabled else R.string.sk_policy_camera_enabled),
                        Toast.LENGTH_SHORT
                    )
                    (pref as SwitchPreferenceCompat).isChecked = enabled
                } else {
                    ShiroikumaToast.show(ctx, ctx.getString(R.string.sk_policy_failed_reason, result.error ?: ctx.getString(R.string.sk_policy_no_reason)), Toast.LENGTH_LONG)
                }
                false  // we set the checked state ourselves, only on a write the platform accepted
            }

        refresh(fragment)
    }

    /**
     * Rebuild the rows from what the platform actually reports.
     *
     * Also the natural moment to notice that the derived accessibility allowlist went stale — the
     * package broadcast is best-effort, and a service silently refusing to stay enabled is exactly
     * the failure the blocklist design exists to avoid.
     */
    fun refresh(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        val isOwner = DeviceOwnerHelper.isDeviceOwner(ctx)

        fragment.findPreference<Preference>(KEY_STATUS)?.apply {
            title = ctx.getString(if (isOwner) R.string.sk_policy_status_owner_title else R.string.sk_policy_status_required_title)
            summary = if (isOwner) {
                ctx.getString(R.string.sk_policy_status_owner_summary)
            } else {
                ctx.getString(R.string.sk_policy_status_required_summary)
            }
        }

        // A row that cannot work is disabled rather than hidden: hiding it would make the section
        // look complete while quietly doing nothing.
        for (key in listOf(KEY_ACCESSIBILITY, KEY_RESTRICTIONS, KEY_VPN, KEY_CAMERA, KEY_CLEAR)) {
            fragment.findPreference<Preference>(key)?.isEnabled = isOwner
        }

        fragment.findPreference<Preference>(KEY_ACCESSIBILITY)?.apply {
            title = danger(ctx.getString(R.string.sk_policy_accessibility_title))
            val blocked = AccessibilityBlocklist.blocked()
            summary = if (blocked.isEmpty()) {
                ctx.getString(R.string.sk_policy_accessibility_none)
            } else {
                ctx.getString(R.string.sk_policy_accessibility_blocked, blocked.joinToString())
            }
        }

        fragment.findPreference<Preference>(KEY_RESTRICTIONS)?.apply {
            title = danger(ctx.getString(R.string.sk_policy_restrictions_title))
            val set = if (isOwner) DevicePolicyApi.userRestrictions(ctx) else emptySet()
            summary = if (set.isEmpty()) {
                ctx.getString(R.string.sk_policy_restrictions_none)
            } else {
                ctx.getString(R.string.sk_policy_restrictions_set, set.joinToString())
            }
        }

        fragment.findPreference<Preference>(KEY_VPN)?.apply {
            title = danger(ctx.getString(R.string.sk_policy_vpn_title))
            summary = ctx.getString(R.string.sk_policy_vpn_summary)
        }

        fragment.findPreference<SwitchPreferenceCompat>(KEY_CAMERA)?.isChecked =
            isOwner && DevicePolicyApi.isCameraDisabled(ctx)

        rebuildAppRows(fragment, isOwner)

        if (isOwner) {
            fragment.lifecycleScope.launch(Dispatchers.IO) {
                runCatching { AccessibilityBlocklist.recomputeIfStale(ctx) }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Per-app rows
    // -----------------------------------------------------------------------------------------

    private fun rebuildAppRows(fragment: PreferenceFragmentCompat, isOwner: Boolean) {
        val ctx = fragment.context ?: return
        val category = fragment.findPreference<CollapsiblePreferenceCategory>(KEY_CATEGORY) ?: return

        // 応用管理 is always listed even when it is not yet authorized — it is the app this exists
        // for, and "where do I turn it on" should not require finding it in a picker first.
        val packages = (PolicyAllowlist.packages() + PolicyAllowlist.OYOKANRI).toSortedSet()

        // Drop the previous generation before rebuilding; keys are stable, so a stale row for a
        // package that is no longer listed would otherwise linger.
        val stale = (0 until category.preferenceCount)
            .map { category.getPreference(it) }
            .filter { it.key?.startsWith(APP_ROW_PREFIX) == true }
        stale.forEach { category.removePreference(it) }

        packages.forEachIndexed { index, pkg ->
            val row = Preference(ctx).apply {
                key = APP_ROW_PREFIX + pkg
                order = APP_ROW_ORDER_BASE + index
                icon = ctx.getDrawable(af.shizuku.manager.R.drawable.ic_admin_panel_settings_24)
                isEnabled = isOwner
                title = label(ctx, pkg)
                summary = appRowSummary(ctx, pkg)
                setOnPreferenceClickListener {
                    DevicePolicyGrantUi.showAppSheet(
                        ctx, pkg, fragment.lifecycleScope
                    ) { refresh(fragment) }
                    true
                }
            }
            category.addPreference(row)
        }
    }

    private const val APP_ROW_PREFIX = "policy_app::"

    private fun appRowSummary(ctx: Context, pkg: String): String {
        if (!PolicyAllowlist.allows(pkg)) return ctx.getString(R.string.sk_policy_app_not_authorized, pkg)
        val scopes = DeviceOwnerHelper.delegatedScopes(ctx, pkg)
        return if (scopes.isEmpty()) {
            ctx.getString(R.string.sk_policy_app_api_only, pkg)
        } else {
            ctx.getString(R.string.sk_policy_app_scopes, pkg, scopes.size)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Device-wide powers
    // -----------------------------------------------------------------------------------------

    private fun confirmThenAccessibility(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        warn(
            ctx,
            ctx.getString(R.string.sk_policy_accessibility_title),
            ctx.getString(R.string.sk_policy_accessibility_warning),
            ctx.getString(R.string.sk_policy_choose_services)
        ) { showAccessibilityPicker(fragment) }
    }

    private fun showAccessibilityPicker(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val services = runCatching { am?.installedAccessibilityServiceList.orEmpty() }
            .getOrDefault(emptyList())
            .mapNotNull { info -> info.resolveInfo?.serviceInfo?.packageName?.let { it to info } }
            .distinctBy { it.first }
            .sortedBy { it.first }

        if (services.isEmpty()) {
            // A partial or empty enumeration is exactly what would bar every service on the device.
            ShiroikumaDialogs.ok(
                ctx,
                ctx.getString(R.string.sk_policy_no_services_title),
                ctx.getString(R.string.sk_policy_no_services_message),
            )
            return
        }

        val pm = ctx.packageManager
        val names = services.map { (pkg, info) ->
            val label = runCatching { info.resolveInfo.loadLabel(pm).toString() }.getOrDefault(pkg)
            "$label\n$pkg"
        }.toTypedArray()
        val blocked = AccessibilityBlocklist.blocked()
        val checked = services.map { it.first in blocked }.toBooleanArray()

        MaterialAlertDialogBuilder(ctx)
            .setTitle(danger(ctx.getString(R.string.sk_policy_blocked_services_title)))
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(android.R.string.cancel, null)
            .setNegativeButton(R.string.sk_policy_apply) { _, _ ->
                val failures = mutableListOf<String>()
                services.forEachIndexed { index, (pkg, _) ->
                    val want = checked[index]
                    if (want != (pkg in AccessibilityBlocklist.blocked())) {
                        val result = AccessibilityBlocklist.set(ctx, pkg, want)
                        if (!result.ok) failures += "$pkg: ${result.error}"
                    }
                }
                refresh(fragment)
                if (failures.isNotEmpty()) {
                    ShiroikumaDialogs.ok(ctx, ctx.getString(R.string.sk_policy_blocks_failed_title), failures.joinToString("\n"))
                }
            }
            .showHouse()
            .also { ShiroikumaDialogs.markDestructive(it, DialogInterface.BUTTON_NEGATIVE) }
    }

    private fun confirmThenRestrictions(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        warn(
            ctx,
            ctx.getString(R.string.sk_policy_restrictions_title),
            ctx.getString(R.string.sk_policy_restrictions_warning),
            ctx.getString(R.string.sk_policy_choose_restrictions)
        ) { showRestrictionPicker(fragment) }
    }

    private fun showRestrictionPicker(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        val keys = DevicePolicyApi.OFFERED_RESTRICTIONS
        val active = DevicePolicyApi.userRestrictions(ctx)
        val checked = keys.map { it in active }.toBooleanArray()

        MaterialAlertDialogBuilder(ctx)
            .setTitle(danger(ctx.getString(R.string.sk_policy_restrictions_title)))
            .setMultiChoiceItems(keys.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(android.R.string.cancel, null)
            .setNegativeButton(R.string.sk_policy_apply) { _, _ ->
                val failures = mutableListOf<String>()
                keys.forEachIndexed { index, key ->
                    if (checked[index] != (key in active)) {
                        val result = DevicePolicyApi.setUserRestriction(ctx, key, checked[index])
                        if (!result.ok) failures += "$key: ${result.error}"
                    }
                }
                refresh(fragment)
                if (failures.isNotEmpty()) {
                    ShiroikumaDialogs.ok(ctx, ctx.getString(R.string.sk_policy_restrictions_failed_title), failures.joinToString("\n"))
                }
            }
            .showHouse()
            .also { ShiroikumaDialogs.markDestructive(it, DialogInterface.BUTTON_NEGATIVE) }
    }

    private fun confirmThenVpn(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        warn(
            ctx,
            ctx.getString(R.string.sk_policy_vpn_title),
            ctx.getString(R.string.sk_policy_vpn_warning),
            ctx.getString(R.string.sk_policy_choose_app)
        ) { showVpnPicker(fragment) }
    }

    private fun showVpnPicker(fragment: PreferenceFragmentCompat) {
        val ctx = fragment.context ?: return
        fragment.lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                runCatching { AppPickerPreference.getApps(ctx) }.getOrDefault(emptyList())
            }
            val sorted = apps.sortedBy { it.label.toString().lowercase() }
            val labels = (listOf(ctx.getString(R.string.sk_policy_vpn_none)) +
                sorted.map { "${it.label}\n${it.packageName}" }).toTypedArray()

            MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.sk_policy_vpn_title)
                .setItems(labels) { _, which ->
                    if (which == 0) {
                        val result = DevicePolicyApi.setAlwaysOnVpn(ctx, null, false)
                        report(ctx, fragment, result.ok, ctx.getString(R.string.sk_policy_vpn_cleared), result.error)
                    } else {
                        askLockdown(fragment, sorted[which - 1].packageName)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .showHouse()
        }
    }

    /**
     * Lockdown gets its own confirmation, separate from choosing the package.
     *
     * Setting the VPN package without lockdown is comparatively mild — traffic still flows if the
     * VPN drops. Lockdown is the setting that can take the phone off the network entirely, so it is
     * not something to acquire as a side effect of picking an app from a list.
     */
    private fun askLockdown(fragment: PreferenceFragmentCompat, pkg: String) {
        val ctx = fragment.context ?: return
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(danger(ctx.getString(R.string.sk_policy_lockdown_title)))
            .setMessage(ctx.getString(R.string.sk_policy_lockdown_message, pkg))
            .setPositiveButton(R.string.sk_policy_without_lockdown) { _, _ ->
                val result = DevicePolicyApi.setAlwaysOnVpn(ctx, pkg, false)
                report(ctx, fragment, result.ok, ctx.getString(R.string.sk_policy_vpn_set, pkg), result.error)
            }
            .setNegativeButton(R.string.sk_policy_with_lockdown) { _, _ ->
                val result = DevicePolicyApi.setAlwaysOnVpn(ctx, pkg, true)
                report(ctx, fragment, result.ok, ctx.getString(R.string.sk_policy_vpn_set_lockdown, pkg), result.error)
            }
            .showHouse()
        ShiroikumaDialogs.markDestructive(dialog, DialogInterface.BUTTON_NEGATIVE)
    }

    // -----------------------------------------------------------------------------------------
    // The escape hatch
    // -----------------------------------------------------------------------------------------

    // -----------------------------------------------------------------------------------------
    // House helpers
    // -----------------------------------------------------------------------------------------

    /**
     * The red 危険 tag, on the row itself — visible before any dialog is opened.
     *
     * A warning that only appears once you have already tapped through is not a warning about
     * whether to tap.
     */
    private fun danger(text: String): CharSequence = SpannableStringBuilder().apply {
        val tag = "危険 "
        append(tag)
        setSpan(ForegroundColorSpan(af.shizuku.manager.shiroikuma.chrome.SkInk.delete), 0, tag.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, tag.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append(text)
    }

    /** The §B.5 pattern: what it does, what it breaks, how to undo it — then Cancel wins the slot. */
    private fun warn(
        ctx: Context,
        title: String,
        message: String,
        proceedLabel: String,
        onProceed: () -> Unit
    ) {
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(danger(title))
            .setMessage(message)
            .setPositiveButton(android.R.string.cancel, null)
            .setNegativeButton(proceedLabel) { _, _ -> onProceed() }
            .showHouse()
        ShiroikumaDialogs.markDestructive(dialog, DialogInterface.BUTTON_NEGATIVE)
    }

    private fun report(
        ctx: Context,
        fragment: PreferenceFragmentCompat,
        ok: Boolean,
        success: String,
        error: String?
    ) {
        refresh(fragment)
        if (ok) ShiroikumaToast.show(ctx, success, Toast.LENGTH_SHORT)
        else ShiroikumaDialogs.ok(ctx, ctx.getString(R.string.sk_policy_failed_title), error ?: ctx.getString(R.string.sk_policy_no_reason))
    }

    private fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Throwable) {
        pkg
    }
}
