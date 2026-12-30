package af.shizuku.manager.shiroikuma

import io.noties.markwon.Markwon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Every help article exists in Japanese, speaks of this app, and shows no raw Markdown */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HelpArticlesTest {
    private val english = File("src/main/assets/knowledgebase")
    private val japanese = File(english, "ja")

    private fun articles(dir: File) = dir.listFiles { f -> f.extension == "md" }!!.sortedBy { it.name }

    private fun headings(f: File) = f.readLines().filter { it.startsWith("#") }.map { it.takeWhile { c -> c == '#' } }

    @Test fun everyArticle_hasAJapaneseOne_ofTheSameBuild() {
        assertEquals(articles(english).map { it.name }, articles(japanese).map { it.name })
        for (f in articles(english)) assertEquals(f.name, headings(f), headings(File(japanese, f.name)))
    }

    @Test fun noArticle_namesUpstreamsApp_orItsServices() {
        for (f in articles(english) + articles(japanese)) {
            val text = f.readText()
            for (word in listOf("Shizuku+", "ShizukuPlus", "af.shizuku.plus.api", "{{")) assertFalse("${f.path}: $word", word in text)
        }
    }

    @Test fun nothing_isLeftUnformatted() {
        val markwon = Markwon.create(RuntimeEnvironment.getApplication())
        for (f in articles(english) + articles(japanese)) {
            val shown = markwon.toMarkdown(f.readText()).toString()
            assertTrue(f.path, shown.isNotBlank())
            val raw = shown.lines().filter { "**" in it }
            assertTrue("${f.path}: $raw", raw.isEmpty())
        }
    }
}
