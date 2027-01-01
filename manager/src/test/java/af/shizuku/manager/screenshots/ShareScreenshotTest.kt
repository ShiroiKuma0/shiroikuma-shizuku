package af.shizuku.manager.screenshots

import af.shizuku.core.ui.ThemeDelegateManager
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.shiroikuma.ColorPicker
import af.shizuku.manager.shiroikuma.ShiroikumaComposeWidgets
import af.shizuku.manager.shiroikuma.ShiroikumaTheme
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkTheme
import af.shizuku.manager.shiroikuma.files.SkFileDialogActivity
import af.shizuku.manager.shiroikuma.files.SkSaveFile
import af.shizuku.manager.shiroikuma.share.SkAppPicker
import af.shizuku.manager.shiroikuma.share.SkShare
import af.shizuku.manager.shiroikuma.share.SkShareEditor
import af.shizuku.manager.shiroikuma.share.SkShareLinks
import af.shizuku.manager.shiroikuma.share.SkSharePicture
import af.shizuku.manager.shiroikuma.share.SkSharePill
import af.shizuku.manager.utils.ThemeDelegateImpl
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration

/** The share dialog, the editor of a pill, the list of the apps and the colour picker */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h900dp-xxhdpi", application = android.app.Application::class)
class ShareScreenshotTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private var opened: ActivityController<SkFileDialogActivity>? = null

    @Before fun app() {
        val app = context as android.app.Application
        af.shizuku.manager.ShizukuApplication::class.java.getDeclaredField("appContext").apply { isAccessible = true }.set(null, app)
        ShizukuSettings.initialize(app)
        rikka.material.app.LocaleDelegate.defaultLocale = app.resources.configuration.locales[0]
        ThemeDelegateManager.setDelegate(ThemeDelegateImpl()); SkTheme.install(app); ShiroikumaTheme.install(app); ShiroikumaComposeWidgets.install()
        File("build/outputs/panels").mkdirs()
    }

    @After fun close() { settle(); opened?.run { pause().stop().destroy() }; settle() }

    private fun settle() = repeat(6) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)); Thread.sleep(10) }

    private fun host(): Activity = Robolectric.buildActivity(SkFileDialogActivity::class.java, SkSaveFile(R.string.sk_files_for_settings).createIntent(context, "a.json")).also { opened = it }.setup().get()

    private fun square(color: Int): Drawable = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.toDrawable(context.resources)

    private fun shoot(view: View, name: String) {
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture).apply { drawColor(Color.DKGRAY) })
        File("build/outputs/panels/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun decor(): View { settle(); return ShadowDialog.getLatestDialog().window!!.decorView }

    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    private fun tap(text: String) {
        val v = views(decor()).first { it is TextView && it.text.toString() == text }
        generateSequence(v) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick(); settle()
    }

    private fun pill(name: String, color: Int, at: String = "app/$name") = SkSharePill(at, name, square(color))

    private fun chat(picture: Int? = Color.rgb(200, 80, 60)): SkSharePill {
        val link = SkShareLinks.Link("shiroikuma.jami", "chat:1", "白い熊 — zápisky", picture?.let { SkSharePicture.ofIcon(square(it)) })
        return SkSharePill(link.key, link.name, square(Color.rgb(0, 120, 200)), null, link)
    }

    private fun share(name: String) {
        val a = host(); val icons = SkIcons.Icon.entries
        SkShareLinks.setEdit(a, "app/2", SkShareLinks.Edit("Termux — nahrát", "terminal", 0xFF33DD33.toInt(), true, true))
        SkShareLinks.setEdit(a, "app/3", SkShareLinks.Edit(null, "heart", 0xFFFF2222.toInt(), false, false))
        SkShareLinks.setEdit(a, "app/4", SkShareLinks.Edit(null, null, 0xFFFF8800.toInt(), true, false, SkSharePicture.ofIcon(square(Color.MAGENTA)), true))
        val pills = listOf(chat()) + List(37) { SkSharePill("app/$it", "App ${it + 1}", if (it < 6) square(Color.rgb(40 * it, 90, 200)) else SkIcons.drawable(a, icons[it % icons.size], Color.CYAN, 28f)) }
        val view = SkShare.preview(a, pills)
        val m = a.resources.displayMetrics; val w = minOf(m.widthPixels - (32 * m.density).toInt(), (620 * m.density).toInt()); val h = (560 * m.density).toInt()
        a.setContentView(view, ViewGroup.LayoutParams(w, h)); settle()
        shoot(view, name)
    }

    @Test fun sharing() = share("share")

    @Test @Config(qualifiers = "ja-w900dp-h800dp-xhdpi") fun sharingWide() = share("share_wide_ja")

    @Test fun editingAnApp() {
        val a = host(); val p = pill("自由作業盤", Color.rgb(90, 0, 160)); var saved = 0
        SkShareEditor(a, p, isNew = false, isProtected = false) { saved++ }.open()
        shoot(decor(), "pill_app")
        assertFalse(views(decor()).any { it is TextView && it.isShown && it.text.toString() == context.getString(R.string.sk_share_editor_reset) })
        views(decor()).filterIsInstance<EditText>().first().setText("Blok"); tap(context.getString(R.string.sk_share_editor_save))
        assertEquals("Blok", SkShareLinks.edits(a)[p.key]?.name); assertEquals(1, saved)
        // back to how it is by itself: nothing is kept
        SkShareEditor(a, p, isNew = false, isProtected = false) { saved++ }.open()
        tap(context.getString(R.string.sk_share_editor_reset)); tap(context.getString(R.string.sk_share_editor_save))
        assertNull(SkShareLinks.edits(a)[p.key]); assertEquals(2, saved)
    }

    @Test fun aProtectedContactIsKeptOnlyWhenAdded() {
        val a = host(); val p = chat()
        SkShareEditor(a, p, isNew = true, isProtected = true) { }.open()
        shoot(decor(), "pill_protected"); tap(context.getString(android.R.string.cancel))
        assertTrue(SkShareLinks.all(a).isEmpty())
        SkShareEditor(a, p, isNew = true, isProtected = true) { }.open(); tap(context.getString(R.string.sk_share_editor_add))
        assertEquals(p.link!!.picture, SkShareLinks.all(a).single().picture)
    }

    private fun changed(name: String) {
        val a = host(); val p = chat(null)
        SkShareLinks.save(a, null, p.link!!, SkShareLinks.Edit("Můj blok", null, 0xFF12AB34.toInt(), true, false, SkSharePicture.ofIcon(square(Color.MAGENTA)), true))
        SkShareEditor(a, p, isNew = false, isProtected = false) { }.open(); shoot(decor(), name)
    }

    @Test fun editingWithTheIconOfAnApp() = changed("pill_app_icon")

    @Test @Config(qualifiers = "ja-w340dp-h700dp-xxhdpi") fun editingNarrow() = changed("pill_narrow_ja")

    @Test @Config(qualifiers = "ja-w412dp-h900dp-xxhdpi") fun aColourWithThePillAsPreview() {
        val a = host(); val p = pill("Termux", Color.DKGRAY)
        SkShareLinks.setEdit(a, p.key, SkShareLinks.Edit(null, "terminal", 0xFF33DD33.toInt(), true, true))
        SkShareEditor(a, p, isNew = false, isProtected = false) { }.open(); tap("…")
        val bars = views(decor()).filterIsInstance<SeekBar>(); assertEquals(listOf(0x33, 0xDD, 0x33), bars.map { it.progress })
        val hex = views(decor()).filterIsInstance<EditText>().single()
        bars[0].progress = 255; settle(); assertEquals("#FFDD33", hex.text.toString())
        hex.setText("#3399F"); assertEquals(255, bars[0].progress)
        hex.setText("#3399FF"); settle(); assertEquals(listOf(0x33, 0x99, 0xFF), bars.map { it.progress }); assertEquals("#3399FF", hex.text.toString())
        shoot(decor(), "pill_colour_ja")
    }

    @Test fun aColourOfThePage() {
        val got = ArrayList<Int>()
        ColorPicker.show(host(), "Accent", 0x80FFFF00.toInt()) { got += it }
        val bars = views(decor()).filterIsInstance<SeekBar>(); assertEquals(listOf(0x80, 255, 255, 0), bars.map { it.progress })
        shoot(decor(), "colour_page"); bars[3].progress = 16; assertEquals(0x80FFFF10.toInt(), got.last())
        tap(context.getString(android.R.string.cancel)); assertEquals(0x80FFFF00.toInt(), got.last())
    }

    private fun apps(name: String) {
        val a = host(); val picker = SkAppPicker(a) { }
        val view = picker.content()
        picker.show(List(40) { SkAppPicker.App(null, if (it % 4 == 0) "白い熊 $it" else "App $it", if (it % 4 == 0) "shiroikuma.a$it" else "com.a$it", it % 4 == 0, square(Color.rgb(6 * it, 120, 200 - 4 * it))) })
        val m = a.resources.displayMetrics
        a.setContentView(view, ViewGroup.LayoutParams(m.widthPixels - (32 * m.density).toInt(), (560 * m.density).toInt())); settle()
        shoot(view, name); picker.onSister(true); settle(); shoot(view, name + "_sister")
        picker.onQuery("a12"); settle(); shoot(view, name + "_found")
    }

    @Test fun choosingAnApp() = apps("apps")

    @Test @Config(qualifiers = "ja-w900dp-h800dp-xhdpi") fun choosingAnAppWide() = apps("apps_wide_ja")

    @Test fun thePictureIsItsMiddleSquare() {
        val wide = Bitmap.createBitmap(600, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (x in 200 until 400) for (y in 0 until 200) wide.setPixel(x, y, if (y < 100) Color.GREEN else Color.BLUE)
        val file = File(context.cacheDir, "a.png").apply { outputStream().use { wide.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val got = (SkSharePicture.decode(context, SkSharePicture.ofFile(context, Uri.fromFile(file))!!) as BitmapDrawable).bitmap
        assertEquals(96, got.width); assertEquals(96, got.height)
        assertEquals(Color.GREEN, got.getPixel(48, 20)); assertEquals(Color.BLUE, got.getPixel(48, 76)); assertEquals(Color.GREEN, got.getPixel(8, 8))
        // the camera was held upright: what lies at the left of the file belongs at the top
        val turned = SkSharePicture.middleSquare(wide, 6); assertEquals(Color.BLUE, turned.getPixel(20, 48)); assertEquals(Color.GREEN, turned.getPixel(76, 48))
        assertNull(SkSharePicture.ofFile(context, Uri.fromFile(File(context.cacheDir, "b.png").apply { writeText("x") })))
    }

    @Test fun anotherDestinationTakesPlaceAndEditsAlong() {
        val edit = SkShareLinks.Edit("X", null, null, false, false, "cGljdHVyZQ==", true)
        val one = SkShareLinks.Link("app", "1", "One"); val two = SkShareLinks.Link("app", "2", "Two"); val three = SkShareLinks.Link("app", "3", "Three")
        SkShareLinks.save(context, null, one, edit); SkShareLinks.save(context, null, two, null)
        assertFalse(SkShareLinks.save(context, one.key, two, edit)); assertTrue(SkShareLinks.save(context, one.key, three, edit))
        assertEquals(listOf(two.key, three.key), SkShareLinks.order(context)); assertEquals(mapOf(three.key to edit), SkShareLinks.edits(context))
        SkShareLinks.remove(context, three); assertTrue(SkShareLinks.edits(context).isEmpty()); assertEquals(listOf(two.key), SkShareLinks.order(context))
    }
}
