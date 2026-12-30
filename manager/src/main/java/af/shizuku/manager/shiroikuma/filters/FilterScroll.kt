package af.shizuku.manager.shiroikuma.filters

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/** Tells the filter head above a Compose list how far the list was scrolled */
internal fun filterScroll(
    head: Array<FilterHead?>,
    list: LazyListState,
) = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        head[0]?.onListScrolled(-consumed.y.toInt(), !list.canScrollBackward)
        return Offset.Zero
    }
}
