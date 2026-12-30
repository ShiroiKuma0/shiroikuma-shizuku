package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import android.content.Context

/** The working sample of the filter head on the UI page: made-up counts, real chips */
class FilterSample(
    private val context: Context,
) : FilterHead.Listener {
    private var chosen = setOf("green")
    private var sister = false
    private var first = false
    private lateinit var head: FilterHead

    fun build(): FilterHead {
        head = FilterHead(context, SCREEN, this)
        head.setHint(context.getString(R.string.app_management_search_hint))
        head.show(model())
        return head
    }

    private fun model(): FilterModel {
        val states =
            listOf(
                FilterModel.State("green", context.getString(R.string.app_management_filter_granted), Icon.CHECK, FilterStyle.green, 21),
                FilterModel.State("red", context.getString(R.string.app_management_filter_denied), Icon.BLOCK, FilterStyle.red, 9),
                FilterModel.State("blue", context.getString(R.string.app_management_filter_hidden), Icon.EYE_OFF, FilterStyle.blue, 2),
            )
        return FilterModel(
            states = states,
            chosen = chosen,
            sisterShown = true,
            sisterOn = sister,
            groups =
                listOf(
                    FilterModel.Group(
                        "show",
                        context.getString(R.string.sk_filter_show),
                        Icon.FUNNEL,
                        FilterStyle.sky,
                        listOf(
                            FilterModel.Chip(
                                "group",
                                context.getString(R.string.sk_filter_group_by_access),
                                Icon.LAYERS,
                                FilterStyle.sky,
                                on = first,
                            ),
                        ),
                    ),
                ),
            found = if (chosen.isEmpty()) 32 else states.filter { it.id in chosen }.sumOf { it.count },
            total = 32,
            defaultPins = listOf(FilterModel.pin("show", "group")),
        )
    }

    override fun onStates(chosen: Set<String>) {
        this.chosen = chosen
        head.show(model())
    }

    override fun onSister(on: Boolean) {
        sister = on
        head.show(model())
    }

    override fun onChip(
        group: String,
        chip: String,
        on: Boolean,
    ) {
        first = on
        head.show(model())
    }

    override fun onClearAll() {
        chosen = emptySet()
        sister = false
        first = false
        head.show(model())
    }

    private companion object {
        const val SCREEN = "sample"
    }
}
