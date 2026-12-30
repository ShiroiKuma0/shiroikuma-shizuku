package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.R
import af.shizuku.manager.database.ActivityEventType
import af.shizuku.manager.database.ActivityLogRecord
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import android.content.Context

/** The filters of the activity log: what the head shows for the state the screen is in */
internal object ActivityLogFilters {
    const val GROUP_BY = "groupby"
    const val STACK = "stack"
    private const val SHOW = "show"
    private const val CONNECTIONS = "connections"

    fun typeLabel(type: ActivityEventType): Int =
        when (type) {
            ActivityEventType.SERVICE_START -> R.string.activity_log_type_start
            ActivityEventType.SERVICE_STOP -> R.string.activity_log_type_stop
            ActivityEventType.CONNECTION -> R.string.activity_log_type_connection
            ActivityEventType.PERMISSION -> R.string.activity_log_type_permission
            ActivityEventType.APP_MANAGEMENT -> R.string.activity_log_type_app_mgmt
            ActivityEventType.WATCHDOG -> R.string.activity_log_type_watchdog
            ActivityEventType.SYSTEM -> R.string.activity_log_type_system
            ActivityEventType.OTHER -> R.string.activity_log_type_other
        }

    private fun look(type: ActivityEventType): Pair<Icon, Int> =
        when (type) {
            ActivityEventType.SERVICE_START -> Icon.PLAY to FilterStyle.green
            ActivityEventType.SERVICE_STOP -> Icon.STOP to FilterStyle.red
            ActivityEventType.CONNECTION -> Icon.LINK to FilterStyle.sky
            ActivityEventType.PERMISSION -> Icon.KEY to FilterStyle.orange
            ActivityEventType.APP_MANAGEMENT -> Icon.LAYERS to FilterStyle.blue
            ActivityEventType.WATCHDOG -> Icon.EYE to FilterStyle.rose
            ActivityEventType.SYSTEM -> Icon.SYSTEM to FilterStyle.rose
            ActivityEventType.OTHER -> Icon.BOLT to FilterStyle.base
        }

    fun model(
        context: Context,
        logs: List<ActivityLogRecord>,
        types: Set<ActivityEventType>,
        connectionsOnly: Boolean,
        stack: Boolean,
        sisterOnly: Boolean,
        grouping: String,
        sort: String,
        found: Int,
    ): FilterModel {
        // only the types that occur, the most frequent first; one that is chosen stays in sight
        val counts = logs.groupingBy { it.eventType }.eachCount()
        val shown = ActivityEventType.entries.filter { it in counts || it in types }.sortedByDescending { counts[it] ?: 0 }

        fun chip(
            id: String,
            label: Int,
            token: Int,
        ) = FilterModel.Chip(
            id,
            context.getString(label),
            null,
            FilterStyle.orange,
            on = id == grouping,
            tokenLabel = context.getString(token),
        )
        return FilterModel(
            states =
                shown.map { type ->
                    val (icon, color) = look(type)
                    FilterModel.State(type.name, context.getString(typeLabel(type)), icon, color, counts[type] ?: 0)
                },
            chosen = types.mapTo(HashSet()) { it.name },
            multiState = true,
            statesLabel = context.getString(R.string.sk_filter_type),
            sisterShown = true,
            sisterOn = sisterOnly,
            groups =
                listOf(
                    FilterModel.Group(
                        SHOW,
                        context.getString(R.string.sk_filter_show),
                        Icon.FUNNEL,
                        FilterStyle.sky,
                        listOf(
                            FilterModel.Chip(
                                CONNECTIONS,
                                context.getString(R.string.sk_filter_connections),
                                Icon.LINK,
                                FilterStyle.sky,
                                on = connectionsOnly,
                                help = context.getString(R.string.sk_filter_connections_help),
                            ),
                            FilterModel.Chip(
                                STACK,
                                context.getString(R.string.sk_filter_stack),
                                Icon.LAYERS,
                                FilterStyle.sky,
                                on = stack,
                                onByDefault = true,
                                help = context.getString(R.string.sk_filter_stack_help),
                            ),
                        ),
                    ),
                    FilterModel.Group(
                        GROUP_BY,
                        context.getString(R.string.sk_filter_group_by),
                        Icon.LIST,
                        FilterStyle.orange,
                        listOf(
                            chip("DATE", R.string.sk_filter_date, R.string.sk_filter_date),
                            chip("APP", R.string.sk_filter_app, R.string.sk_filter_by_app),
                            chip("TYPE", R.string.sk_filter_type, R.string.sk_filter_by_type),
                            chip("NONE", R.string.sk_filter_none, R.string.sk_filter_by_none),
                        ),
                        kind = FilterModel.Group.Kind.CHOICE,
                        defaultChip = "DATE",
                    ),
                    FilterModel.Group(
                        FilterGroups.SORT,
                        context.getString(R.string.sk_filter_sort_by),
                        Icon.SORT,
                        FilterStyle.base,
                        listOf(
                            "NEWEST" to R.string.changelog_sort_newest,
                            "OLDEST" to R.string.changelog_sort_oldest,
                            "BY_APP" to R.string.activity_log_sort_by_app,
                            "BY_TYPE" to R.string.activity_log_sort_by_type,
                            "MOST_ACTIVE" to R.string.activity_log_sort_most_active,
                        ).map { (id, label) ->
                            FilterModel.Chip(id, context.getString(label), null, FilterStyle.base, on = id == sort)
                        },
                        kind = FilterModel.Group.Kind.SORT,
                        defaultChip = "NEWEST",
                    ),
                ),
            found = found,
            total = logs.size,
            defaultPins = listOf(FilterModel.pin(SHOW, CONNECTIONS)),
        )
    }
}
