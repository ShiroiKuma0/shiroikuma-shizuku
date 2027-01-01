package af.shizuku.manager.shiroikuma.files

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.skRole
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.filters.FilterHead
import af.shizuku.manager.shiroikuma.filters.FilterModel
import android.content.Context
import android.widget.ScrollView
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

// The search of the file dialog as it is seen (白い熊, 2026-12-31; the theme's "The list, its tools and the places"): the field,
// the pills under it, the help with the tags, "How to search", and the filters above what was found. What it finds, and how
// the text changes, is SkFileSearch.kt's.

/** The three ways to search; the sign of each stands in the place of an icon. */
internal enum class SkSearchWay(val sign: String, @StringRes val label: Int, val role: SkRole) {
    NAME("Aa", R.string.sk_search_name, SkRole.SEARCH_NAME),
    TAGS("--", R.string.sk_search_tags, SkRole.SEARCH_TAGS),
    REGEX("^…$", R.string.sk_search_regex, SkRole.SEARCH_REGEX),
}

/** What stands in the place of the path and the list while it is open. */
internal enum class SkSearchPanel { HOW, TAGS }

/** One search, from the tap on its tool until it ends; it begins with the name. */
internal class SkSearchState {
    var typed by mutableStateOf(TextFieldValue(""))
        private set
    var regex by mutableStateOf(false)
        private set
    var panel by mutableStateOf<SkSearchPanel?>(null)
    var kind by mutableStateOf<SkFoundKind?>(null)
    var tags by mutableStateOf(emptySet<String>())
    var untagged by mutableStateOf(false)

    /** The tag part that a tap on "Name" took out; the next tap on "Tags" brings it back. */
    private var aside = ""

    val text: String get() = typed.text

    /** The tags are searched as soon as " -- " stands in the text, and no longer when it is taken out. */
    val way: SkSearchWay get() = when { regex -> SkSearchWay.REGEX; SkSearchText.tagsFrom(text) >= 0 -> SkSearchWay.TAGS; else -> SkSearchWay.NAME }

    /** What is looked for; null with an empty field, where the open directory stays in sight. */
    val spec: SkSearchSpec? get() = if (text.isBlank()) null else SkSearchSpec(if (regex) text else text.trim(), regex, kind, tags, untagged)

    fun type(value: TextFieldValue) {
        typed = if ('\n' in value.text) value.copy(value.text.replace('\n', ' ')) else value
        if (panel == SkSearchPanel.TAGS && way != SkSearchWay.TAGS) panel = null
    }

    fun write(text: String) { typed = TextFieldValue(text, TextRange(text.length)) }

    fun go(to: SkSearchWay) {
        if (to != SkSearchWay.TAGS && panel == SkSearchPanel.TAGS) panel = null
        if (to == way) return
        when (to) {
            SkSearchWay.NAME -> { regex = false; SkSearchText.split(text).let { (name, tags) -> if (tags.isNotEmpty()) { aside = tags; write(name) } } }
            SkSearchWay.TAGS -> { regex = false; write(if (aside.isNotEmpty() && SkSearchText.tagsFrom(text) < 0) text + aside else SkSearchText.toTags(text)); aside = "" }
            // a sign with nothing behind it was only the way of the tags
            SkSearchWay.REGEX -> { if (SkSearchText.word(text)?.isEmpty() == true && text.trimEnd().endsWith("--")) write(SkSearchText.split(text).first); regex = true }
        }
    }

    fun clearFilters() { kind = null; tags = emptySet(); untagged = false }
    fun clear() { write(""); aside = ""; regex = false; panel = null; clearFilters() }
}

/** What [search] finds under [at], growing while the directories are walked; null while nothing is looked for. */
@Composable
internal fun rememberFound(search: SkSearchState?, at: File, hidden: Boolean, again: Int, order: SkFiles.Order, list: List<SkTag>): State<SkFound?> {
    val tree = remember(search, at, hidden, again) { if (search == null) null else SkFileTree(at, hidden) }
    val spec = search?.spec
    // walked from the opening of the search on, so that the names are there when something is typed
    LaunchedEffect(tree) { if (tree != null) withContext(Dispatchers.IO) { tree.walk { isActive } } }
    return produceState<SkFound?>(null, tree, spec, order, list) {
        if (tree == null || spec == null) { value = null; return@produceState }
        withContext(Dispatchers.Default) {
            val finder = tree.Finder(spec, list, order)
            var wait = 100L
            while (isActive) {
                val found = finder.more { isActive } ?: break
                value = found
                if (found.done) break
                delay(wait); wait = (wait * 2).coerceAtMost(1000)
            }
        }
    }
}

@Composable
internal fun rememberTagList(): List<SkTag> {
    val path = SkTagStore.path
    return produceState(emptyList<SkTag>(), path) { value = withContext(Dispatchers.IO) { SkTagStore.tags() } }.value
}

/** The part of the text that asks for tags, bold and in their colour. */
private class TagInk(val color: Color, val on: Boolean) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val from = if (on) SkSearchText.tagsFrom(text.text) else -1
        val inked = if (from < 0) text else AnnotatedString(text.text, listOf(AnnotatedString.Range(SpanStyle(color = color, fontWeight = FontWeight.Bold), from, text.length)))
        return TransformedText(inked, OffsetMapping.Identity)
    }
}

@Composable
internal fun SearchField(s: SkSearchState, frame: Color, onEnd: () -> Unit) {
    val focus = remember { FocusRequester() }; val label = stringResource(R.string.sk_search_field)
    val tagInk = skRole(SkRole.SEARCH_TAGS); val way = s.way
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BasicTextField(
        s.typed, { s.type(it) }, Modifier.fillMaxWidth().padding(horizontal = 14.dp).focusRequester(focus).semantics { contentDescription = label }, singleLine = true,
        textStyle = TextStyle(color = skRole(SkRole.FIELD_TEXT), fontSize = 16.sp), cursorBrush = SolidColor(skRole(SkRole.FIELD_TEXT)),
        visualTransformation = remember(tagInk, way) { TagInk(tagInk, way == SkSearchWay.TAGS) },
        decorationBox = { field ->
            Row(Modifier.border(1.25.dp, frame, CircleShape).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = skRole(SkRole.FILE_TOOL), modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(start = 8.dp, top = 10.dp, bottom = 10.dp)) { if (s.text.isEmpty()) Text(label, color = skRole(SkRole.NOTE), fontSize = 16.sp, maxLines = 1); field() }
                RoundTap(Icons.Rounded.Close, stringResource(if (s.text.isEmpty()) R.string.sk_files_search_end else R.string.sk_search_empty)) { if (s.text.isEmpty()) onEnd() else s.clear() }
            }
        },
    )
}

@Composable
private fun RoundTap(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = skRole(SkRole.FILE_TOOL), modifier = Modifier.size(20.dp))
    }

/** A small pill of the search: outlined, thick while it is [on]. */
@Composable
private fun Small(on: Boolean, frame: Color, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val shape = skPillShape()
    Row(
        modifier.heightIn(min = 34.dp).clip(shape).border(if (on) 3.dp else 1.25.dp, frame, shape).clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
private fun Word(text: String, color: Color, bold: Boolean = false, size: Int = 15) =
    Text(text, color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The ways to search and the way to the help, under the field; where the line is too short they wrap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchPills(s: SkSearchState) {
    val focus = LocalFocusManager.current
    val frame = skRole(SkRole.PILL_FRAME); val ink = skRole(SkRole.PILL_TEXT)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SkSearchWay.entries.forEach { w ->
            val on = w == s.way
            Small(on, frame, { s.go(w) }) { Word(w.sign, skRole(w.role), bold = true); Box(Modifier.width(6.dp)); Word(stringResource(w.label), ink, on) }
        }
        val open = s.panel == SkSearchPanel.HOW
        Small(open, frame, { s.panel = if (open) null else { focus.clearFocus(); SkSearchPanel.HOW } }) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = skRole(SkRole.SEARCH_HOW), modifier = Modifier.size(18.dp)); Box(Modifier.width(6.dp))
            Word(stringResource(R.string.sk_search_how), ink, open)
        }
    }
}

@Composable
private fun TagChip(o: SkSearchText.Offer, on: Boolean, onClick: () -> Unit) {
    val blue = skRole(SkRole.SEARCH_TAGS)
    Small(on, blue, onClick) {
        Word(o.tag, skRole(SkRole.DIALOG_TEXT), on, 14)
        if (o.also.isNotEmpty()) { Box(Modifier.width(6.dp)); Word(o.also, skRole(SkRole.NOTE), size = 13) }
        Box(Modifier.width(6.dp)); Word(o.count.toString(), blue, size = 13)
    }
}

/** The tags that begin with the word being typed, and at the end of the line the way to all of them. */
@Composable
internal fun TagOffers(s: SkSearchState, all: SkCounted, list: List<SkTag>) {
    val focus = LocalFocusManager.current
    val offers = remember(s.text, all, list) { SkSearchText.offers(s.text, all, list) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            offers.forEach { o -> TagChip(o, false) { s.write(SkSearchText.completed(s.text, o.tag)) } }
        }
        val open = s.panel == SkSearchPanel.TAGS
        Small(open, skRole(SkRole.PILL_FRAME), { s.panel = if (open) null else { focus.clearFocus(); SkSearchPanel.TAGS } }, Modifier.padding(start = 8.dp)) {
            Word(stringResource(R.string.sk_search_all_tags), skRole(SkRole.PILL_TEXT), open, 14)
            Icon(Icons.Rounded.ArrowDropDown, null, tint = skRole(SkRole.PILL_TEXT), modifier = Modifier.size(18.dp))
        }
    }
}

/** The frame of what stands in the place of the path and the list, with its title and the way out. */
@Composable
internal fun SearchPanel(s: SkSearchState, all: SkCounted, list: List<SkTag>, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(modifier.border(1.25.dp, skRole(SkRole.PILL_FRAME), shape).clip(shape)) {
        val narrow = maxWidth < 480.dp
        Column(Modifier.fillMaxSize()) {
            val title = when { s.panel == SkSearchPanel.TAGS -> R.string.sk_search_choose; s.way == SkSearchWay.TAGS -> R.string.sk_search_how_tags; s.way == SkSearchWay.REGEX -> R.string.sk_search_how_regex; else -> R.string.sk_search_how_name }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(title), color = skRole(SkRole.DIALOG_TITLE), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                RoundTap(Icons.Rounded.Close, stringResource(R.string.sk_search_panel_close)) { s.panel = null }
            }
            if (s.panel == SkSearchPanel.TAGS) AllTags(s, all, list) else How(s, narrow)
        }
    }
}

@Composable
private fun PanelWord(text: String) = Text(text, color = skRole(SkRole.NOTE), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun AllTags(s: SkSearchState, all: SkCounted, list: List<SkTag>) {
    val panel = remember(s.text, all, list) { SkSearchText.panel(s.text, all, list) }
    val words = listOf(R.string.sk_search_chosen, R.string.sk_search_group_tags, R.string.sk_search_group_codes, R.string.sk_search_group_years, R.string.sk_search_unlisted).map { stringResource(it) }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text(stringResource(R.string.sk_search_choose_note), color = skRole(SkRole.NOTE), fontSize = 14.sp) }
        chips(words[0], panel.chosen, s, list)
        panel.groups.forEach { (name, of) -> chips(name.ifEmpty { words[1] }, of, s, list) }
        chips(words[2], panel.codes, s, list)
        chips(words[3], panel.years, s, list)
        // without a list every tag is only what was found
        chips(if (list.isEmpty()) words[1] else words[4], panel.unlisted, s, list)
    }
}

/** One heading and its chips; laid in blocks, so that thousands of tags do not have to be drawn at once. */
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.chips(name: String, of: List<SkSearchText.Offer>, s: SkSearchState, list: List<SkTag>) {
    if (of.isEmpty()) return
    item { PanelWord(name) }
    of.chunked(60).forEach { some ->
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                some.forEach { o -> TagChip(o, SkSearchText.has(s.text, o.tag, list)) { s.write(SkSearchText.toggled(s.text, o.tag, list)) } }
            }
        }
    }
}

private val TAG_SAMPLES = listOf(
    "sumo -- 相撲" to R.string.sk_search_eg_both, "-- [227]" to R.string.sk_search_eg_code, "-- 2019" to R.string.sk_search_eg_year, "-- 相撲 歴史" to R.string.sk_search_eg_and,
    "-- 相撲|歴史" to R.string.sk_search_eg_or, "-- 相撲 -歴史" to R.string.sk_search_eg_not, "--" to R.string.sk_search_eg_all,
)
private val REGEX_SIGNS = listOf(
    "." to R.string.sk_search_sign_any, ".*" to R.string.sk_search_sign_many, "^   $" to R.string.sk_search_sign_ends, "[abc]   [0-9]" to R.string.sk_search_sign_set, "\\d" to R.string.sk_search_sign_digit,
    "*   +   ?   {4}" to R.string.sk_search_sign_times, "a|b   ( )" to R.string.sk_search_sign_or, "\\.   \\[   \\(" to R.string.sk_search_sign_self,
)
private val REGEX_SAMPLES = listOf(
    "\\.pdf$" to R.string.sk_search_eg_pdf, "^IMG_2026" to R.string.sk_search_eg_img, "\\.(jpg|png)$" to R.string.sk_search_eg_pictures, "\\[227\\]" to R.string.sk_search_eg_contains,
)

/** How the way in use is searched; a tap on an example puts it into the field. */
@Composable
private fun How(s: SkSearchState, narrow: Boolean) {
    val way = s.way; val ink = skRole(SkRole.DIALOG_TEXT); val note = skRole(SkRole.NOTE)
    @Composable fun line(@StringRes text: Int, color: Color) = Text(stringResource(text), color = color, fontSize = 15.sp, lineHeight = 20.sp)
    @Composable fun samples(of: List<Pair<String, Int>>, role: SkRole) = of.forEach { (sample, says) ->
        Explained(narrow, says, ink) { Small(false, skRole(role), { s.write(sample); s.panel = null }) { Word(sample, skRole(role), bold = true, size = 14) } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (way) {
            SkSearchWay.NAME -> { line(R.string.sk_search_name_1, ink); line(R.string.sk_search_name_2, ink); line(R.string.sk_search_name_3, note) }
            SkSearchWay.TAGS -> {
                line(R.string.sk_search_tags_1, ink); line(R.string.sk_search_tags_2, ink)
                PanelWord(stringResource(R.string.sk_search_examples)); samples(TAG_SAMPLES, SkRole.SEARCH_TAGS)
                Box(Modifier.size(2.dp)); line(R.string.sk_search_tags_3, note); line(R.string.sk_search_tags_4, note)
            }
            SkSearchWay.REGEX -> {
                line(R.string.sk_search_regex_1, ink)
                PanelWord(stringResource(R.string.sk_search_signs))
                REGEX_SIGNS.forEach { (sign, says) -> Explained(narrow, says, ink) { Word(sign, skRole(SkRole.SEARCH_REGEX), bold = true) } }
                PanelWord(stringResource(R.string.sk_search_examples)); samples(REGEX_SAMPLES, SkRole.SEARCH_REGEX)
            }
        }
    }
}

/** What is explained and its explanation: side by side, or on a narrow screen under each other. */
@Composable
private fun Explained(narrow: Boolean, @StringRes says: Int, ink: Color, what: @Composable () -> Unit) {
    if (narrow) Column { what(); Text(stringResource(says), color = ink, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 12.dp, top = 2.dp)) }
    else Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(0.35f)) { what() }; Text(stringResource(says), color = ink, fontSize = 15.sp, lineHeight = 19.sp, modifier = Modifier.weight(0.65f)) }
}

private class KindLook(@StringRes val label: Int, val role: SkRole, val icon: SkIcons.Icon)

private fun look(kind: SkFoundKind) = when (kind) {
    SkFoundKind.DIRECTORIES -> KindLook(R.string.sk_search_kind_directories, SkRole.FOUND_DIRECTORIES, SkIcons.Icon.DIRECTORY)
    SkFoundKind.PICTURES -> KindLook(R.string.sk_search_kind_pictures, SkRole.FOUND_PICTURES, SkIcons.Icon.PICTURE)
    SkFoundKind.VIDEOS -> KindLook(R.string.sk_search_kind_videos, SkRole.FOUND_VIDEOS, SkIcons.Icon.FILM)
    SkFoundKind.AUDIO -> KindLook(R.string.sk_search_kind_audio, SkRole.FOUND_AUDIO, SkIcons.Icon.MUSIC)
    SkFoundKind.DOCUMENTS -> KindLook(R.string.sk_search_kind_documents, SkRole.FOUND_DOCUMENTS, SkIcons.Icon.DOCUMENT)
    SkFoundKind.ARCHIVES -> KindLook(R.string.sk_search_kind_archives, SkRole.FOUND_ARCHIVES, SkIcons.Icon.ARCHIVE)
    SkFoundKind.APPS -> KindLook(R.string.sk_search_kind_apps, SkRole.FOUND_APPS, SkIcons.Icon.LAYERS)
    SkFoundKind.OTHER -> KindLook(R.string.sk_search_kind_other, SkRole.FOUND_OTHER, SkIcons.Icon.MORE)
}

/** Under this name the filter head keeps its order, its pins and whether it is unfolded. Never renamed. */
internal const val SEARCH_SCREEN = "files_search"

private const val CODES = "codes"
private const val YEARS = "years"
private const val TAGS = "tags"
private const val UNTAGGED = "\n"

/** The house's own filter head over what was found, without its search field; no higher than [most], then it scrolls. */
@Composable
internal fun SearchFilters(s: SkSearchState, found: SkFound, most: Dp, onFold: (Boolean) -> Unit) {
    val context = LocalContext.current
    val fold by rememberUpdatedState(onFold)
    val model = remember(found, s.kind, s.tags, s.untagged, context) { filterModel(context, s, found) }
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { c ->
            CappedScroll(c).apply {
                addView(
                    FilterHead(c, SEARCH_SCREEN, object : FilterHead.Listener {
                        override fun onStates(chosen: Set<String>) { s.kind = chosen.firstOrNull()?.let { SkFoundKind.valueOf(it) } }
                        override fun onChip(group: String, chip: String, on: Boolean) {
                            if (chip == UNTAGGED) s.untagged = on else s.tags = if (on) s.tags + chip else s.tags - chip
                        }
                        override fun onClearAll() = s.clearFilters()
                    }).apply {
                        withoutSearch()
                        onFolded = { fold(it) }
                    },
                )
            }
        },
        update = { box -> box.most = Pills.dp(box.context, most.value); (box.getChildAt(0) as FilterHead).show(model) },
    )
}

private fun filterModel(context: Context, s: SkSearchState, found: SkFound): FilterModel {
    val carrying = context.getString(R.string.sk_search_only_tag)
    fun chips(of: List<Pair<String, Int>>, role: SkRole, mine: (String) -> Boolean): List<FilterModel.Chip> {
        val counts = of.toMap()
        // what is on stays in sight, although nothing that was found may carry it any more
        return (s.tags.filter { mine(it) && it !in counts }.map { it to 0 } + of.filter { it.first in s.tags } + of.filter { it.first !in s.tags }.take(80))
            .map { (tag, n) -> FilterModel.Chip(tag, tag, null, SkRoles[role], on = tag in s.tags, count = n, help = carrying.format(tag)) }
    }
    val untagged = FilterModel.Chip(UNTAGGED, context.getString(R.string.sk_search_untagged), null, SkRoles[SkRole.SEARCH_TAGS], on = s.untagged, count = found.tags.untagged, help = context.getString(R.string.sk_search_only_untagged))
    return FilterModel(
        states = SkFoundKind.entries.filter { (found.kinds[it] ?: 0) > 0 || it == s.kind }
            .map { k -> look(k).let { FilterModel.State(k.name, context.getString(it.label), it.icon, SkRoles[it.role], found.kinds[k] ?: 0) } },
        chosen = setOfNotNull(s.kind?.name),
        statesLabel = context.getString(R.string.sk_search_group_kind),
        groups = listOf(
            FilterModel.Group(CODES, context.getString(R.string.sk_search_group_codes), SkIcons.Icon.CODE, SkRoles[SkRole.FOUND_CODES], chips(found.tags.codes, SkRole.FOUND_CODES) { SkTags.isCode(it) }),
            FilterModel.Group(YEARS, context.getString(R.string.sk_search_group_years), SkIcons.Icon.CALENDAR, SkRoles[SkRole.FOUND_YEARS], chips(found.tags.years, SkRole.FOUND_YEARS) { SkTags.isYear(it) }),
            FilterModel.Group(TAGS, context.getString(R.string.sk_search_group_tags), SkIcons.Icon.TAG, SkRoles[SkRole.SEARCH_TAGS], listOf(untagged) + chips(found.tags.words, SkRole.SEARCH_TAGS) { !SkTags.isCode(it) && !SkTags.isYear(it) }),
        ).filter { it.chips.isNotEmpty() },
        found = found.count,
        total = found.total,
    )
}

/** Scrolls what is in it as soon as it is higher than [most] pixels. */
private class CappedScroll(context: Context) : ScrollView(context) {
    var most = Int.MAX_VALUE
        set(value) { if (field != value) { field = value; requestLayout() } }

    init { isVerticalScrollBarEnabled = false }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) most else minOf(most, MeasureSpec.getSize(heightMeasureSpec))
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST))
    }
}
