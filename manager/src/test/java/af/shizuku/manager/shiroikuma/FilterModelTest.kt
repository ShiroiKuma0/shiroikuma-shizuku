package af.shizuku.manager.shiroikuma

import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.filters.FilterModel
import af.shizuku.manager.shiroikuma.filters.FilterModel.Chip
import af.shizuku.manager.shiroikuma.filters.FilterModel.Group
import af.shizuku.manager.shiroikuma.filters.FilterModel.State
import af.shizuku.manager.shiroikuma.filters.ShareBarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of the filter head that need no screen: what is on, what a tap chooses, who gets how much bar */
class FilterModelTest {
    private fun state(
        id: String,
        count: Int,
    ) = State(id, id, Icon.CHECK, 0, count)

    private fun sort(
        chosen: String,
        reversed: Boolean,
    ) = Group(
        "sort",
        "Sort by",
        Icon.SORT,
        0,
        listOf("name", "date").map { Chip(it, it, null, 0, on = it == chosen) },
        kind = Group.Kind.SORT,
        defaultChip = "name",
        reversed = reversed,
    )

    @Test fun defaultOrder_isNotOn_butReversedOrOtherOrderIs() {
        assertEquals(0, FilterModel(groups = listOf(sort("name", false))).onCount())
        assertEquals(1, FilterModel(groups = listOf(sort("name", true))).onCount())
        assertEquals(1, FilterModel(groups = listOf(sort("date", false))).onCount())
    }

    @Test fun badge_countsStatesFamilyAndSwitches_butNotWhatIsOnByDefault() {
        val show = Group("show", "Show", Icon.FUNNEL, 0, listOf(Chip("a", "a", null, 0, on = true), Chip("b", "b", null, 0, on = true, onByDefault = true)))
        val m = FilterModel(states = listOf(state("x", 1), state("y", 2)), chosen = setOf("x"), sisterOn = true, groups = listOf(show))
        assertEquals(3, m.onCount())
    }

    @Test fun bar_choosesOne_andASecondTapGoesBackToAll() {
        val m = FilterModel(states = listOf(state("x", 1), state("y", 2)), chosen = setOf("x", "y"), multiState = true)
        assertEquals(setOf("x"), m.afterBarTap("x"))
        assertEquals(emptySet<String>(), FilterModel(chosen = setOf("x")).afterBarTap("x"))
    }

    @Test fun chips_addAndRemove_whereSeveralStatesMayBeOn() {
        val m = FilterModel(chosen = setOf("x"), multiState = true)
        assertEquals(setOf("x", "y"), m.afterChipTap("y"))
        assertEquals(emptySet<String>(), m.afterChipTap("x"))
        assertEquals(setOf("y"), FilterModel(chosen = setOf("x")).afterChipTap("y"))
    }

    @Test fun all_countsWhatTheScreenSays() {
        val states = listOf(state("granted", 3), state("denied", 20), state("hidden", 1))
        assertEquals(24, FilterModel(states = states).statesTotal())
        assertEquals(23, FilterModel(states = states, allCount = 23).statesTotal())
    }

    @Test fun storedOrder_keepsNewFiltersAtTheEnd_andForgetsGoneOnes() {
        assertEquals(listOf("c", "a", "b"), FilterModel.ordered(listOf("a", "b", "c"), listOf("c", "gone", "a")))
    }

    @Test fun pin_roundTrip() {
        assertEquals("show" to "group", FilterModel.unpin(FilterModel.pin("show", "group")))
        assertNull(FilterModel.unpin("nonsense"))
    }

    @Test fun bar_givesEverySegmentItsLeast_andFillsTheRoom() {
        val w = ShareBarView.widths(listOf(400, 4, 0 + 1), 300f, 16f)
        assertEquals(300f, w.sum(), 0.1f)
        assertTrue(w.all { it >= 15.99f })
        assertTrue(w[0] > 260f)
    }

    @Test fun bar_tooManySegments_shareTheRoomEvenly() {
        assertEquals(listOf(10f, 10f, 10f), ShareBarView.widths(listOf(9, 1, 1), 30f, 16f))
        assertEquals(emptyList<Float>(), ShareBarView.widths(emptyList(), 30f, 16f))
    }
}
