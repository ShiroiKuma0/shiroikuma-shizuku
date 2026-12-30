package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import android.content.Context

/** The groups every screen builds alike */
internal object FilterGroups {
    const val SORT = "sort"

    /**
     * “Sort by”: [orders] are id and label. The chosen one shows with an arrow which way it runs;
     * a second tap turns it round.
     */
    fun sort(
        context: Context,
        orders: List<Pair<String, String>>,
        chosen: String,
        default: String,
        reversed: Boolean,
    ): FilterModel.Group =
        FilterModel.Group(
            SORT,
            context.getString(R.string.sk_filter_sort_by),
            Icon.SORT,
            FilterStyle.base,
            orders.map { (id, label) ->
                val on = id == chosen
                val shown = if (on) label + (if (reversed) " ↑" else " ↓") else label
                FilterModel.Chip(id, shown, null, FilterStyle.base, on = on)
            },
            kind = FilterModel.Group.Kind.SORT,
            defaultChip = default,
            reversed = reversed,
        )
}
