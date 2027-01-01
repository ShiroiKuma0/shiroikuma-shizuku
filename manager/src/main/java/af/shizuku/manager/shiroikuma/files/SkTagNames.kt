/*
 * The tags of a file name, in plain Kotlin. Ported unchanged from 白い熊 書類管理 (skui/SkTagNames.kt,
 * without its report and quotation marks): every app reads names alike, so a rule is changed there
 * first and taken over here, never written anew (白い熊, 2026-12-31).
 *
 * 白い熊 names files `Title (Author) -- [codes] (year) tags.ext`: everything after the LAST
 * " -- " and before the extension is the tag part. The rules, shared with 白い熊 自由作業盤
 * (its `ShotNaming.kt`: `ShotTags`, `ShotTag`, `ShotTagList` — keep the two alike):
 *
 * - Tags are separated by spaces; a comma is read as a space. A tag of two words is joined
 *   by "-"; "_" is the sign of a sub-tag: `dogs_ficek` is found by `dogs`.
 * - Brackets without a space between them are ONE code: `[06][277]` is not `[06]`.
 * - Years: `(2023)`, a range `(2020~2023)`, open-ended `(2020~)`; older names have
 *   `(2020-2023)` — both are read, "~" is written.
 * - Written order: codes, then years, then the words by the alphabet (case ignored).
 * - Matching ignores case and the marks above Latin letters, never those of Kana.
 */

package af.shizuku.manager.shiroikuma.files

import java.text.Normalizer
import java.util.regex.PatternSyntaxException

object SkTags {
    const val SEPARATOR = " -- "

    private val FULL_WIDTH = mapOf(
        '/' to '／', '\\' to '＼', ':' to '：', '*' to '＊', '?' to '？', '"' to '＂',
        '<' to '＜', '>' to '＞', '|' to '｜'
    )
    private val SPACES = Regex("\\s+")

    /** Codes first, then years, then the words by the alphabet; each tag once. */
    fun order(tags: List<String>): List<String> {
        val all = tags.map(::clean).filter { it.isNotEmpty() }.distinct()
        val codes = all.filter { isCode(it) }
        val years = all.filter { !isCode(it) && it.startsWith("(") }
        val words = all.filter { !isCode(it) && !it.startsWith("(") }
        return codes + years + words.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
    }

    /** One tag is one word: what is inside it is joined by "-". */
    fun clean(tag: String): String {
        val text = buildString(tag.length) {
            tag.forEach { append(if (it.isISOControl()) ' ' else FULL_WIDTH[it] ?: it) }
        }
        return text.replace(SPACES, " ").replace(SEPARATOR, " – ").trim().trimStart('.')
            .replace(' ', '-').replace(",", "")
    }

    /** Lower case and without the marks above Latin letters, so that "sumo" finds "Sumō". */
    fun fold(text: String): String =
        // Most names are plain ASCII: nothing to take apart there.
        if (text.all { it < '\u0080' }) {
            text.lowercase()
        } else {
            Normalizer.normalize(text, Normalizer.Form.NFD)
                .filter { it !in '\u0300'..'\u036F' }
                .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
                .lowercase()
        }

    fun isCode(tag: String): Boolean = tag.startsWith("[")

    fun isYear(tag: String): Boolean = SkYears.ofTag(tag) != null

    /** The tag itself and what stands before each "_" of it: `a_b_c` gives `a_b_c`, `a_b`, `a`. */
    fun heads(tag: String): List<String> {
        val heads = ArrayList<String>()
        heads += tag
        var end = tag.lastIndexOf('_')
        while (end > 0) {
            heads += tag.substring(0, end)
            end = tag.lastIndexOf('_', end - 1)
        }
        return heads
    }

    /** Whether the tag [folded] is [form], or a sub-tag of it. */
    fun fits(folded: String, form: String): Boolean =
        folded == form || (folded.length > form.length && folded.startsWith(form) &&
            folded[form.length] == '_')
}

/** A year, or a span of years; an open end is the least or the greatest number. */
class SkYears(val from: Int, val to: Int) {
    fun overlaps(other: SkYears): Boolean = from <= other.to && other.from <= to

    companion object {
        private val SPAN = Regex("(\\d{4})?(?:\\s*([~\\-–〜～])\\s*(\\d{4})?)?")

        /** A tag of a name: `(2023)`, `(2020~2023)`, `(2020-2023)`, `(2020~)`. */
        fun ofTag(tag: String): SkYears? =
            if (tag.length > 2 && tag.startsWith("(") && tag.endsWith(")")) {
                of(tag.substring(1, tag.length - 1))
            } else {
                null
            }

        /** A term of a query: as a tag, or bare — `2019`, `2019~2022`, `2019~`. */
        fun ofTerm(term: String): SkYears? = ofTag(term) ?: of(term)

        private fun of(text: String): SkYears? {
            val match = SPAN.matchEntire(text) ?: return null
            val first = match.groupValues[1].toIntOrNull()
            val sign = match.groupValues[2]
            val last = match.groupValues[3].toIntOrNull()
            return when {
                first == null && last == null -> null
                sign.isEmpty() -> SkYears(first!!, first)
                else -> SkYears(first ?: Int.MIN_VALUE, last ?: Int.MAX_VALUE)
                    .takeIf { it.from <= it.to }
            }
        }
    }
}

/** A file name taken apart: what stands before " -- ", the tags, and the extension. */
class SkTagName(val base: String, val tags: List<String>, val extension: String) {
    /** The name with these tags instead, in the written order; the rest is left as it is. */
    fun with(tags: List<String>): String {
        val ordered = SkTags.order(tags)
        return base + (if (ordered.isEmpty()) "" else SkTags.SEPARATOR + ordered.joinToString(" ")) +
            extension
    }

    companion object {
        private val BREAKS = Regex("[\\s,、\u3000]+")

        fun split(name: String, isDirectory: Boolean = false): SkTagName {
            val dot = if (isDirectory) name.length else extensionStart(name)
            val stem = name.substring(0, dot)
            val extension = name.substring(dot)
            val at = stem.lastIndexOf(SkTags.SEPARATOR)
            if (at < 0) {
                return SkTagName(stem, emptyList(), extension)
            }
            val tags = stem.substring(at + SkTags.SEPARATOR.length).split(BREAKS)
                .filter { it.isNotEmpty() }
            return SkTagName(stem.substring(0, at), tags, extension)
        }

        // Where the extension begins: at the last dot, when what follows is a short run of
        // letters and digits with a letter in it — "v1.2" at the end of a name is none.
        // ".tar.gz" and its kin count as one.
        private fun extensionStart(name: String): Int {
            val dot = name.lastIndexOf('.')
            if (dot <= 0 || !isExtension(name, dot)) {
                return name.length
            }
            val before = name.lastIndexOf('.', dot - 1)
            return if (before > 0 && dot - before == 4 &&
                name.regionMatches(before, ".tar", 0, 4, ignoreCase = true)) {
                before
            } else {
                dot
            }
        }

        private fun isExtension(name: String, dot: Int): Boolean {
            val length = name.length - dot - 1
            if (length !in 1..8) {
                return false
            }
            var letter = false
            for (index in dot + 1 until name.length) {
                val c = name[index]
                if (!c.isLetterOrDigit()) {
                    return false
                }
                letter = letter || c.isLetter()
            }
            return letter
        }
    }
}

/** A name with what the search needs of it, worked out once and on demand. */
class SkNameFacts(val name: String) {
    private var _folded: String? = null
    val folded: String
        get() = _folded ?: SkTags.fold(name).also { _folded = it }

    private var _parts: SkTagName? = null
    val parts: SkTagName
        get() = _parts ?: SkTagName.split(name).also { _parts = it }

    private var _foldedBase: String? = null
    val foldedBase: String
        get() = _foldedBase ?: SkTags.fold(parts.base).also { _foldedBase = it }

    private var _foldedTags: List<String>? = null
    val foldedTags: List<String>
        get() = _foldedTags ?: parts.tags.map(SkTags::fold).also { _foldedTags = it }

    private var _years: List<SkYears>? = null
    val years: List<SkYears>
        get() = _years ?: parts.tags.mapNotNull(SkYears::ofTag).also { _years = it }

    /** Whether the name has this tag (folded), or a sub-tag of it. */
    fun hasTag(form: String): Boolean = foldedTags.any { SkTags.fits(it, form) }
}

/** One tag of the list: the form written into names, and the other words that find it. */
class SkTag(val name: String, val also: List<String> = emptyList(), val group: String = "") {
    /** For the filter line of a chip dialog: any part of the name or of the other words. */
    fun fits(query: String): Boolean {
        val q = SkTags.fold(query.trim())
        return q.isEmpty() || SkTags.fold(name).contains(q) ||
            also.any { SkTags.fold(it).contains(q) }
    }
}

/**
 * The tag list, an Org file:
 *
 *     * Subjects
 *     - 哲学 :: philosophy
 *     - 相撲 :: Sumō sumo
 *     - cars
 *
 * The first word of an item is what is written into names; the words after "::" also find
 * it. A headline groups the chips and means nothing else.
 */
object SkTagList {
    fun parse(text: String): List<SkTag> {
        var group = ""
        val out = ArrayList<SkTag>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("* ") || line.startsWith("** ") ->
                    group = line.trimStart('*').trim()
                line.startsWith("- ") || line.startsWith("+ ") -> {
                    val item = line.drop(2).trim()
                    val name = SkTags.clean(item.substringBefore("::").trim())
                    val also = if ("::" in item) {
                        item.substringAfter("::").split(' ', ',', '、', '\u3000')
                            .map { it.trim() }.filter { it.isNotEmpty() }
                    } else {
                        emptyList()
                    }
                    if (name.isNotEmpty() && out.none { it.name == name }) {
                        out += SkTag(name, also, group)
                    }
                }
            }
        }
        return out
    }

    /** The file's text with these tags added as items at its end. */
    fun append(text: String, tags: List<String>): String =
        buildString {
            append(text)
            if (text.isNotEmpty() && !text.endsWith("\n")) {
                append('\n')
            }
            tags.forEach { append("- ").append(it).append('\n') }
        }

    /** Every folded form that means the same as [term]: itself, and its tag's other words. */
    fun forms(list: List<SkTag>, term: String): Set<String> {
        val folded = SkTags.fold(term)
        val forms = LinkedHashSet<String>()
        forms += folded
        for (tag in list) {
            val name = SkTags.fold(tag.name)
            val also = tag.also.map(SkTags::fold)
            if (name == folded || folded in also) {
                forms += name
                forms += also
            }
        }
        return forms
    }
}

/**
 * A search as it is typed. Written like a name: `sumo -- [227] 2019 相撲`. What stands before
 * " -- " must be part of the name's part before its " -- "; what stands after it is matched
 * against the tags only, each term a whole tag or the head of a tag before "_":
 *
 * - several terms must all fit; `-term` must not; `a|b` is either;
 * - a year (`2019`) finds `(2019)` and every span that holds it, `2019~2022` what overlaps;
 * - a word is matched through the tag list: `sumo` finds `相撲`;
 * - " -- " with nothing after it finds everything that is tagged.
 *
 * A query without " -- " is looked for in the whole name, as the search always did. With
 * [regex] the whole query is one regular expression over the whole name instead.
 */
class SkTagQuery private constructor(
    private val expression: Regex?,
    private val plain: String?,
    private val base: String,
    private val terms: List<Term>,
    /** Why nothing can be found: a regular expression that cannot be read. */
    val error: String?
) {
    private class Term(val excludes: Boolean, val choices: List<Choice>)

    private class Choice(val forms: Set<String>, val years: SkYears?)

    fun matches(facts: SkNameFacts): Boolean {
        if (error != null) {
            return false
        }
        if (expression != null) {
            return expression.containsMatchIn(facts.name)
        }
        if (plain != null) {
            return facts.folded.contains(plain)
        }
        if (facts.parts.tags.isEmpty()) {
            return false
        }
        if (base.isNotEmpty() && !facts.foldedBase.contains(base)) {
            return false
        }
        return terms.all { term -> term.choices.any { fits(facts, it) } != term.excludes }
    }

    /** The same for a bare name, without taking apart what cannot fit anyway. */
    fun matchesName(name: String): Boolean =
        when {
            error != null -> false
            expression != null -> expression.containsMatchIn(name)
            plain != null -> SkTags.fold(name).contains(plain)
            !name.contains(SkTags.SEPARATOR) -> false
            else -> matches(SkNameFacts(name))
        }

    private fun fits(facts: SkNameFacts, choice: Choice): Boolean =
        choice.forms.any { facts.hasTag(it) } ||
            (choice.years != null && facts.years.any { it.overlaps(choice.years) })

    companion object {
        private val DIVIDE = Regex("(?:^|\\s)--(?:\\s|$)")
        private val BREAKS = Regex("[\\s,、\u3000]+")

        /** Where the " -- " of a query stands, with the blanks beside it; null without one. */
        fun divider(query: String): IntRange? = DIVIDE.findAll(query).lastOrNull()?.range

        fun parse(query: String, regex: Boolean, list: List<SkTag>): SkTagQuery {
            if (regex) {
                return try {
                    SkTagQuery(Regex(query, RegexOption.IGNORE_CASE), null, "", emptyList(), null)
                } catch (e: PatternSyntaxException) {
                    SkTagQuery(null, null, "", emptyList(), e.description ?: e.message ?: "?")
                }
            }
            val divide = DIVIDE.findAll(query).lastOrNull()
                ?: return SkTagQuery(null, SkTags.fold(query), "", emptyList(), null)
            val base = SkTags.fold(query.substring(0, divide.range.first).trim())
            val terms = query.substring(divide.range.last + 1).split(BREAKS)
                .filter { it.isNotEmpty() && it != "-" }
                .map { word ->
                    val excludes = word.startsWith("-")
                    val choices = word.removePrefix("-").split('|').filter { it.isNotEmpty() }
                        .map { choice(it, list) }
                    Term(excludes, choices)
                }
                .filter { it.choices.isNotEmpty() }
            return SkTagQuery(null, null, base, terms, null)
        }

        private fun choice(text: String, list: List<SkTag>): Choice =
            when {
                // A code is a whole tag, and nothing else: "[06]" is not "[06][277]".
                SkTags.isCode(text) -> Choice(setOf(SkTags.fold(text)), null)
                else -> {
                    val years = SkYears.ofTerm(text)
                    // A bare number may also be a word tag ("1984"); a year in its
                    // parentheses is a year only.
                    val forms = if (years != null && text.startsWith("(")) {
                        emptySet()
                    } else {
                        SkTagList.forms(list, text)
                    }
                    Choice(forms, years)
                }
            }
    }
}

/**
 * What the tag help of a search field does to the query (without a regular expression): the
 * word that is being typed, the terms that are there, one more or one less of them.
 */
object SkTagTyping {
    private val BLANKS = charArrayOf(' ', '\t', ',', '、', '\u3000')

    private fun tagPart(query: String): String? =
        SkTagQuery.divider(query)?.let { query.substring(it.last + 1) }

    /** The query with a " -- " in it, ready for a tag to be typed. */
    fun withDivider(query: String): String =
        when {
            SkTagQuery.divider(query) != null -> query
            query.isBlank() -> "-- "
            else -> query.trimEnd() + SkTags.SEPARATOR
        }

    /** What stands before " -- ", and the part from it on (empty without one). */
    fun split(query: String): Pair<String, String> {
        val divider = SkTagQuery.divider(query) ?: return query to ""
        return query.substring(0, divider.first) to query.substring(divider.first)
    }

    /** The word at the end of the tag part that is still being typed; empty after a blank. */
    fun word(query: String): String {
        val part = tagPart(query) ?: return ""
        return part.substring(part.lastIndexOfAny(BLANKS) + 1).removePrefix("-")
            .substringAfterLast('|')
    }

    /** The word that is being typed replaced by the whole [tag], and a blank after it. */
    fun complete(query: String, tag: String): String =
        withDivider(query).let {
            val before = it.dropLast(word(it).length)
            // Right after the "--" a blank is missing still.
            before + (if (before.endsWith("--")) " " else "") + tag + " "
        }

    fun terms(query: String): List<String> =
        tagPart(query)?.split(*BLANKS)?.filter { it.isNotEmpty() && it != "-" }.orEmpty()

    /** The terms, without "-" and "|", that stand for [tag]: itself or a word of the list. */
    fun termsOf(query: String, tag: String, list: List<SkTag>): List<String> =
        terms(query).filter { term ->
            !term.startsWith("-") && '|' !in term && SkTags.fold(tag) in
                (if (SkTags.isCode(term)) setOf(SkTags.fold(term)) else SkTagList.forms(list, term))
        }

    fun add(query: String, tag: String): String =
        withDivider(query).trimEnd() + " " + tag + " "

    fun remove(query: String, terms: List<String>): String {
        val divider = SkTagQuery.divider(query) ?: return query
        val left = terms(query).filter { it !in terms }
        return query.substring(0, divider.first) + (if (divider.first == 0) "-- " else " -- ") +
            left.joinToString("") { "$it " }
    }
}

/** Counts of the tags of many names: for the chips of a search and for the report. */
class SkTagCounts {
    val codes = LinkedHashMap<String, Int>()
    val years = LinkedHashMap<String, Int>()
    val words = LinkedHashMap<String, Int>()
    var tagged = 0
        private set
    var untagged = 0
        private set

    /** [heads] counts a sub-tag for what stands before its "_" too. */
    fun add(parts: SkTagName, heads: Boolean) {
        if (parts.tags.isEmpty()) {
            ++untagged
            return
        }
        ++tagged
        // Each word once for a name: "a_b a_c" is one name with "a", not two.
        val wordsHere = LinkedHashSet<String>()
        for (tag in parts.tags.distinct()) {
            when {
                SkTags.isCode(tag) -> count(codes, tag)
                SkTags.isYear(tag) -> count(years, tag)
                heads -> wordsHere += SkTags.heads(tag)
                else -> wordsHere += tag
            }
        }
        wordsHere.forEach { count(words, it) }
    }

    private fun count(counts: MutableMap<String, Int>, tag: String) {
        counts[tag] = (counts[tag] ?: 0) + 1
    }

    companion object {
        /** The most used first; of equally used ones the earlier in the alphabet. */
        fun sorted(counts: Map<String, Int>): List<Pair<String, Int>> =
            counts.entries.map { it.key to it.value }.sortedWith(
                compareByDescending<Pair<String, Int>> { it.second }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first }
            )
    }
}
