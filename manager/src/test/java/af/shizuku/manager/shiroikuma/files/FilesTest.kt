package af.shizuku.manager.shiroikuma.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class FilesTest {
    private val own = "/storage/emulated/0"

    @Test fun anAddressOfAndroidsPickerIsThePathItNames() {
        assertEquals("$own/tmp", SkFiles.pathOf("primary:tmp", own))
        assertEquals(own, SkFiles.pathOf("primary:", own))
        assertEquals("/storage/1A2B-3C4D/Knihy/PDF", SkFiles.pathOf("1A2B-3C4D:Knihy/PDF", own))
        assertNull(SkFiles.pathOf("raw:/x", own)); assertNull(SkFiles.pathOf("primary:../x", own)); assertNull(SkFiles.pathOf("msf:12", own))
    }

    @Test fun aPathLeadsBackToItsAddress() {
        listOf("primary:tmp", "primary:", "1A2B-3C4D:Knihy/PDF", "1A2B-3C4D:").forEach { assertEquals(it, SkFiles.idOf(SkFiles.pathOf(it, own)!!, own)) }
        assertNull(SkFiles.idOf("/data/x", own)); assertNull(SkFiles.idOf("/storage/emulated/01", own))
    }

    @Test fun theDirectoriesComeFirstInEveryOrder() {
        val all = listOf(SkFiles.Entry("b.pdf", false, 5, 1), SkFiles.Entry("z", true, 0, 1), SkFiles.Entry("A.pdf", false, 1, 9), SkFiles.Entry("d", true, 0, 5))
        assertEquals(listOf("d", "z", "A.pdf", "b.pdf"), SkFiles.sorted(all, SkFiles.Order.NAME).map { it.name })
        assertEquals(listOf("d", "z", "A.pdf", "b.pdf"), SkFiles.sorted(all, SkFiles.Order.DATE).map { it.name })
        assertEquals(listOf("d", "z", "b.pdf", "A.pdf"), SkFiles.sorted(all, SkFiles.Order.SIZE).map { it.name })
    }

    @Test fun theDialogBeginsAtTheNearestDirectoryThatIsThere() {
        val root = File.createTempFile("sosa", "").apply { delete(); mkdir() }; val outside = root.parentFile
        try {
            val volumes = listOf(SkFiles.Volume(root, "x")); val sub = File(root, "a").apply { mkdir() }
            assertEquals(sub, SkFiles.nearest(File(sub, "gone/deeper"), volumes))
            assertEquals(root, SkFiles.nearest(null, volumes)); assertEquals(root, SkFiles.nearest(outside, volumes))
        } finally { root.deleteRecursively() }
    }

    @Test fun byKindTheFilesStandByTheirEndings() {
        val all = listOf("b.zip", "a.zip", "z.PDF", "none").map { SkFiles.Entry(it, false, 1, 1) } + SkFiles.Entry("x.zip", true, 0, 1)
        assertEquals(listOf("x.zip", "none", "z.PDF", "a.zip", "b.zip"), SkFiles.sorted(all, SkFiles.Order.KIND).map { it.name })
    }

    @Test fun aTypedPathIsMadePlain() {
        assertEquals("$own/tmp", SkFiles.typed(" /sdcard/tmp/ ", own)?.path); assertEquals(own, SkFiles.typed("/sdcard", own)?.path)
        assertEquals("$own/a b", SkFiles.typed("file://$own/x/../a b", own)?.path); assertEquals("/sdcard2/x", SkFiles.typed("/sdcard2/x", own)?.path)
        assertNull(SkFiles.typed("tmp", own)); assertNull(SkFiles.typed("", own))
    }

    @Test fun theDirectoryUsedLastStandsFirstAndOnce() {
        assertEquals(listOf("b", "a", "c"), SkFiles.used(listOf("a", "b", "c"), "b"))
        assertEquals(12, SkFiles.used((1..20).map { "$it" }, "x").size)
    }

    @Test fun aSizeIsSaidInTheUnitThatKeepsItShort() {
        assertEquals("999 B", SkFiles.size(999)); assertEquals("1.15 MB", SkFiles.size(1205862)); assertEquals("58.60 GB", SkFiles.size(62921270886))
    }

    @Test fun aKindTakesTheEndingsItNames() {
        assertEquals(true, SkFileKind.ANY.endings.isEmpty())
        SkFileKind.entries.forEach { k -> assertEquals(k.endings, k.endings.map { it.lowercase() }.toSet()) }
    }
}
