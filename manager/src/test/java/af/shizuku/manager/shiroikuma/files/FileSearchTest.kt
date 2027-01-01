package af.shizuku.manager.shiroikuma.files

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FileSearchTest {
    private lateinit var root: File
    private val list = SkTagList.parse("* Subjects\n- 相撲 :: Sumō sumo\n- 歴史 :: history\n* Other\n- cars\n")

    @Before fun make() {
        root = Files.createTempDirectory("sosa").toFile()
        listOf(
            "Basho (Smith) -- [227] (2018~2020) 相撲 歴史.epub", "sumo.txt", ".hidden sumo.txt", "Documents/Banzuke (Sato) -- [227] (2019) 相撲.pdf",
            "Documents/deep/Keiko -- [06][227] (2021) 相撲_稽古.pdf", "Documents/deep/plain.jpg", "Documents/sumo pictures/a.png",
        ).forEach { File(root, it).apply { parentFile!!.mkdirs(); writeText("x") } }
        // a link round in a ring must not be followed
        Files.createSymbolicLink(File(root, "Documents/ring").toPath(), root.toPath())
    }

    @After fun clear() { File(root, "Documents/ring").delete(); root.deleteRecursively() }

    private fun find(text: String, regex: Boolean = false, hidden: Boolean = false, kind: SkFoundKind? = null, tags: Set<String> = emptySet(), untagged: Boolean = false): SkFound =
        SkFileTree(root, hidden).apply { walk { true } }.Finder(SkSearchSpec(text, regex, kind, tags, untagged), list, SkFiles.Order.NAME).more { true }!!

    private fun SkFound.names() = groups.flatMap { it.second }.map { it.name.take(6) }.toSet()

    @Test fun aNameIsFoundInTheOpenDirectoryAndBelow() {
        val found = find("SUMO")
        assertEquals(listOf("" to listOf("sumo.txt"), "Documents" to listOf("sumo pictures")), found.groups.map { (d, e) -> d to e.map { it.name } })
        assertEquals("Documents/sumo pictures", found.groups[1].second.single().path)
        assertEquals(1L, found.groups[0].second.single().size); assertTrue(found.done)
        assertEquals(3, find("sumo", hidden = true).count)
    }

    @Test fun tagsAreFoundByTheListsOtherWordsTheirHeadsAndTheYears() {
        assertEquals(setOf("Basho ", "Banzuk", "Keiko "), find("-- sumo").names())
        assertEquals(setOf("Basho ", "Banzuk"), find("-- 2019").names())
        assertEquals(setOf("Banzuk", "Keiko "), find("-- 相撲 -歴史").names())
        assertEquals(setOf("Basho "), find("bash -- [227]").names())
        assertEquals(3, find("--").count)
    }

    @Test fun anExpressionSearchesTheWholeNameAndSaysWhatIsWrongWithIt() {
        assertEquals(setOf("plain.", "a.png"), find("\\.(jpg|png)$", regex = true).names())
        val wrong = find("(", regex = true); assertNotNull(wrong.error); assertEquals(0, wrong.count)
        // the sign of the tags means nothing in an expression
        assertEquals(3, find(" -- ", regex = true).count)
    }

    @Test fun theFiltersNarrowAndTheKindsAreCountedBeforeTheKindNarrows() {
        val found = find("--", kind = SkFoundKind.DOCUMENTS, tags = setOf("[227]"))
        assertEquals(2, found.count); assertEquals(mapOf(SkFoundKind.DOCUMENTS to 2), found.kinds)
        val pictures = find("a", kind = SkFoundKind.PICTURES, untagged = true)
        assertEquals(setOf("plain.", "a.png"), pictures.names()); assertEquals(0, pictures.kinds[SkFoundKind.DOCUMENTS] ?: 0)
        assertEquals("相撲" to 3, find("--").tags.words.first())
    }

    @Test fun aNameCountsOnceForTheHeadOfItsTags() {
        val counts = SkTagCounts().apply { add(SkTagName.split("T -- a_b a_c.pdf"), true) }
        assertEquals(mapOf("a" to 1, "a_b" to 1, "a_c" to 1), counts.words.toMap())
    }

    @Test fun aSearchThatIsCutShortFindsNothing() { assertNull(SkFileTree(root, false).apply { walk { true } }.Finder(SkSearchSpec("a", false), list, SkFiles.Order.NAME).more { false }) }

    @Test fun theSignOfTheTagsIsPutInAndTakenOut() {
        assertEquals("sumo -- ", SkSearchText.toTags("sumo")); assertEquals("-- ", SkSearchText.toTags("")); assertEquals("a -- b", SkSearchText.toTags("a -- b"))
        assertEquals("sumo" to " -- 相撲", SkSearchText.split("sumo -- 相撲")); assertEquals("" to "-- 相撲 ", SkSearchText.split("-- 相撲 ")); assertEquals("a" to "", SkSearchText.split("a"))
        assertEquals(4, SkSearchText.tagsFrom("sumo -- x")); assertEquals(-1, SkSearchText.tagsFrom("a--b"))
    }

    @Test fun aSuggestionCompletesTheWordBeingTyped() {
        assertEquals("sumo -- 相撲 ", SkSearchText.completed("sumo -- 相", "相撲")); assertEquals("-- 相撲 [227] ", SkSearchText.completed("-- 相撲 ", "[227]"))
        assertEquals("-- 相撲|歴史 ", SkSearchText.completed("-- 相撲|歴", "歴史")); assertEquals("-- 相撲 ", SkSearchText.completed("--", "相撲"))
        val all = find("--").all
        assertEquals(listOf("相撲", "相撲_稽古"), SkSearchText.offers("-- 相", all, list).map { it.tag })
        assertEquals(listOf("相撲" to "Sumō"), SkSearchText.offers("-- sum", all, list).map { it.tag to it.also })
        assertEquals("[227]", SkSearchText.offers("-- 2", all, list).first().tag)
        assertEquals("相撲", SkSearchText.offers("-- ", all, list).first().tag)
        assertTrue(SkSearchText.offers("sumo", all, list).isEmpty())
    }

    @Test fun aTagIsTakenIntoTheSearchAndOutAgain() {
        val one = SkSearchText.toggled("sumo -- ", "相撲", list)
        assertEquals("sumo -- 相撲 ", one); assertTrue(SkSearchText.has(one, "相撲", list))
        assertEquals("sumo -- ", SkSearchText.toggled(one, "相撲", list))
        assertEquals("-- [227] ", SkSearchText.toggled("-- sumo [227]", "相撲", list))
        assertEquals("-- 歴史 ", SkSearchText.toggled("-- 相撲|歴史", "相撲", list))
        // what is shut out is not chosen
        assertFalse(SkSearchText.has("-- -相撲", "相撲", list))
    }

    @Test fun thePanelHasTheListsGroupsAndWhatTheListDoesNotHave() {
        val p = SkSearchText.panel("-- sumo", find("--").all, list)
        assertEquals(listOf("相撲"), p.chosen.map { it.tag }); assertEquals(listOf("Subjects", "Other"), p.groups.map { it.first })
        assertEquals(listOf(3, 1), p.groups[0].second.map { it.count }); assertEquals(listOf("相撲_稽古"), p.unlisted.map { it.tag })
        assertEquals(listOf("[227]", "[06][227]"), p.codes.map { it.tag })
        assertTrue(SkSearchText.panel("-- ", SkCounted(), emptyList()).groups.isEmpty())
    }

    @Test fun theRulesOfTheNamesAreThoseOfTheOtherApps() {
        assertEquals("sumo", SkTags.fold("Sumō")); assertEquals("か゛が".length, SkTags.fold("か゛が").length); assertEquals("が", SkTags.fold("が"))
        assertEquals(listOf("[06][277]", "(2020~)", "a", "b"), SkTagName.split("T (A) -- [06][277] (2020~) a, b.tar.gz").tags)
        assertEquals(".tar.gz", SkTagName.split("x.tar.gz").extension)
    }
}
