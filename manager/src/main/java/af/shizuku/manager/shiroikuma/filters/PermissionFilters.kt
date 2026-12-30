package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import android.content.Context

/** The filters of one app's permissions in Permission Manager */
internal object PermissionFilters {
    const val GRANTED = "granted"
    const val PRIVILEGED = "privileged"
    private const val REVOKED = "revoked"
    private const val RUNTIME = "runtime"
    private const val KIND = "kind"

    fun model(
        context: Context,
        grantedCount: Int,
        privilegedCount: Int,
        granted: Boolean?,
        privileged: Boolean?,
        orders: List<Pair<String, String>>,
        order: String,
        defaultOrder: String,
        reversed: Boolean,
        found: Int,
        total: Int,
    ): FilterModel {
        fun kind(
            id: String,
            label: Int,
            icon: Icon,
            on: Boolean,
            count: Int,
            opposite: String,
        ) = FilterModel.Chip(id, context.getString(label), icon, FilterStyle.sky, on = on, count = count, opposite = opposite)
        return FilterModel(
            states =
                listOf(
                    FilterModel.State(
                        GRANTED,
                        context.getString(R.string.permission_manager_filter_granted),
                        Icon.CHECK,
                        FilterStyle.green,
                        grantedCount,
                    ),
                    FilterModel.State(
                        REVOKED,
                        context.getString(R.string.permission_manager_filter_revoked),
                        Icon.BLOCK,
                        FilterStyle.red,
                        total - grantedCount,
                    ),
                ),
            chosen = granted?.let { setOf(if (it) GRANTED else REVOKED) } ?: emptySet(),
            groups =
                listOf(
                    FilterModel.Group(
                        KIND,
                        context.getString(R.string.sk_filter_type),
                        Icon.KEY,
                        FilterStyle.sky,
                        listOf(
                            kind(
                                PRIVILEGED,
                                R.string.permission_manager_filter_privileged,
                                Icon.BOLT,
                                privileged == true,
                                privilegedCount,
                                RUNTIME,
                            ),
                            kind(
                                RUNTIME,
                                R.string.permission_manager_filter_runtime,
                                Icon.PERSON,
                                privileged == false,
                                total - privilegedCount,
                                PRIVILEGED,
                            ),
                        ),
                    ),
                    FilterGroups.sort(context, orders, order, defaultOrder, reversed),
                ),
            found = found,
            total = total,
            defaultPins = listOf(FilterModel.pin(KIND, PRIVILEGED), FilterModel.pin(KIND, RUNTIME)),
        )
    }
}
