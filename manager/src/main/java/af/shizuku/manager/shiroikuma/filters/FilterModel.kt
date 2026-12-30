package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon

/**
 * What a [FilterHead] shows. The screen owns the state of its filters; after every change it hands
 * the head a fresh model. Everything is named by plain ids, which are also what the head stores for
 * the order and the pins of a screen — so an id, once shipped, is not renamed.
 */
class FilterModel(
    /** The exclusive states the items fall into — the share bar. Empty where there are none */
    val states: List<State> = emptyList(),
    /** The chosen states; empty is “All” */
    val chosen: Set<String> = emptySet(),
    /** Several states may be on together: a chip then adds or removes its state. The bar always chooses one */
    val multiState: Boolean = false,
    /** How many items “All” shows, where that is not every item; -1: the sum of the states */
    val allCount: Int = -1,
    /** What the states are called on this screen; null is “State” */
    val statesLabel: String? = null,
    /** Whether the screen lists apps, and so carries 族 */
    val sisterShown: Boolean = false,
    val sisterOn: Boolean = false,
    val groups: List<Group> = emptyList(),
    /** How many items are shown, and of how many; -1 is not known */
    val found: Int = -1,
    val total: Int = -1,
    /** The pins of a screen on which nothing was pinned or unpinned yet — see [pin] */
    val defaultPins: List<String> = emptyList(),
) {
    class State(
        val id: String,
        val label: String,
        val icon: Icon,
        val color: Int,
        val count: Int,
    )

    class Chip(
        val id: String,
        val label: String,
        val icon: Icon?,
        val color: Int,
        val on: Boolean = false,
        /** -1: no count */
        val count: Int = -1,
        /** What it is called as a token of the row, where its group's name no longer stands beside it */
        val tokenLabel: String = label,
        /** On unless switched off: it is then nothing the user turned on, so it makes no token */
        val onByDefault: Boolean = false,
        /** The filter that is its opposite: a tap on the lit chip switches to that one */
        val opposite: String? = null,
        /** What a held chip says it does; null is the general sentence */
        val help: String? = null,
    )

    class Group(
        val id: String,
        val label: String,
        val icon: Icon,
        val color: Int,
        val chips: List<Chip>,
        val kind: Kind = Kind.SWITCHES,
        /** For a group in which exactly one chip is on: the one of a fresh start */
        val defaultChip: String? = null,
        /** The default order, but turned round: also something that is on */
        val reversed: Boolean = false,
    ) {
        /** SWITCHES: each on its own. CHOICE: exactly one. SORT: exactly one, and always the last line */
        enum class Kind { SWITCHES, CHOICE, SORT }

        /** The chips of this group that count as on */
        fun lit(): List<Chip> =
            when (kind) {
                Kind.SWITCHES -> chips.filter { it.on && !it.onByDefault }
                else -> chips.filter { it.on && (it.id != defaultChip || reversed) }
            }

        fun chip(id: String): Chip? = chips.firstOrNull { it.id == id }
    }

    fun state(id: String): State? = states.firstOrNull { it.id == id }

    fun group(id: String): Group? = groups.firstOrNull { it.id == id }

    fun statesTotal(): Int = if (allCount >= 0) allCount else states.sumOf { it.count }

    /** The number in the badge */
    fun onCount(): Int = states.count { it.id in chosen } + (if (sisterOn) 1 else 0) + groups.sumOf { it.lit().size }

    /** What a tap on [id] in the share bar chooses: that state alone, or “All” when it is the one on */
    fun afterBarTap(id: String): Set<String> = if (chosen == setOf(id)) emptySet() else setOf(id)

    /** What a tap on the chip of [id] chooses */
    fun afterChipTap(id: String): Set<String> =
        when {
            !multiState -> afterBarTap(id)
            id in chosen -> chosen - id
            else -> chosen + id
        }

    companion object {
        /** The group id of the states, as pins and orders name it */
        const val GROUP_STATE = "state"
        private const val PIN_SEP = '\u001E'

        fun pin(
            group: String,
            chip: String,
        ): String = "$group$PIN_SEP$chip"

        fun unpin(pin: String): Pair<String, String>? {
            val cut = pin.indexOf(PIN_SEP)
            return if (cut <= 0) null else pin.substring(0, cut) to pin.substring(cut + 1)
        }

        /** [ids] in the stored [order]; what the order does not know keeps its built place at the end */
        fun ordered(
            ids: List<String>,
            order: List<String>,
        ): List<String> {
            val known = order.filter { it in ids }.distinct()
            return known + ids.filter { it !in known }
        }
    }
}
