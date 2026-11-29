package af.shizuku.manager.home

import af.shizuku.manager.home.changelog.ChangeKind
import af.shizuku.manager.home.changelog.ChangelogParser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogFormatAndParseTest {
    // Fork: the three formatNotes_* tests are gone with the method they tested. The fork's
    // changelog dialog reads the bundled assets/changelog.md and never formats release notes
    // fetched from GitHub.
    @Test
    fun changelogParser_parsesUnicodeBulletAndExtractsRecentHighlightsFallback() {
        val raw =
            """
            # 13.7.0.r3216

            ### Other
            • Update README.md (6e75b679)

            ## 📦 Recent Releases

            | Release | Highlight |
            |:--|:--|
            | [13.7.0.r3213](https://github.com/thejaustin/ShizukuPlus/releases/tag/13.7.0.r3213) | fix: fewer crashes from old crash reports |
            | [13.7.0.r3210](https://github.com/thejaustin/ShizukuPlus/releases/tag/13.7.0.r3210) | feat: quick safety check when an app asks |
            """.trimIndent()

        val sections = ChangelogParser.parse(raw)
        assertFalse("Sections list must not be empty", sections.isEmpty())
        assertTrue("Should classify fix highlight", sections.any { it.kind == ChangeKind.FIX })
        assertTrue("Should classify feature highlight", sections.any { it.kind == ChangeKind.FEATURE })
    }

    @Test
    fun changelogParser_usesAppNoteAndTrimsLongEntriesToFirstSentence() {
        val raw =
            """
            # 14.0.0

            ## What's new

            ### ✨ Features
            - **Scopes** — Dev wording about binder transactions. <!--app: **Choose what each app can do** — Limit an app to what it needs. -->
            - **Long one** — Plain first sentence here. Then a lot of technical detail about the AIDL stub and the binder cache that goes on well past the limit so it must be trimmed ([#12](https://github.com/x/y/issues/12)).
            """.trimIndent()

        val items = ChangelogParser.parse(raw).flatMap { s -> s.items.map { it.text } }
        assertTrue(items.any { it == "**Choose what each app can do** — Limit an app to what it needs." })
        assertTrue(items.any { it == "**Long one** — Plain first sentence here." })
    }
}
