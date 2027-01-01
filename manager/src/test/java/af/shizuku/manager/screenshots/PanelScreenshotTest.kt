package af.shizuku.manager.screenshots

import af.shizuku.core.ui.ThemeDelegateManager
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.shiroikuma.ShiroikumaComposeWidgets
import af.shizuku.manager.shiroikuma.ShiroikumaTheme
import af.shizuku.manager.shiroikuma.chrome.SkTheme
import af.shizuku.manager.shiroikuma.files.SkChooseDirectory
import af.shizuku.manager.shiroikuma.files.SkFileAccess
import af.shizuku.manager.shiroikuma.files.SkFileDialogActivity
import af.shizuku.manager.shiroikuma.files.SkFileKind
import af.shizuku.manager.shiroikuma.files.SkOpenFile
import af.shizuku.manager.shiroikuma.files.SkOpenPicture
import af.shizuku.manager.shiroikuma.files.SkSaveFile
import af.shizuku.manager.utils.ThemeDelegateImpl
import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.os.Environment
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.After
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

/** The file dialog as each call site opens it, driven through its own activity */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h900dp-xxhdpi", application = android.app.Application::class)
class PanelScreenshotTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val root get() = Environment.getExternalStorageDirectory()

    @Before fun files() {
        // what ShizukuApplication sets up for every activity
        val app = context as android.app.Application
        af.shizuku.manager.ShizukuApplication::class.java.getDeclaredField("appContext").apply { isAccessible = true }.set(null, app)
        ShizukuSettings.initialize(app)
        rikka.material.app.LocaleDelegate.defaultLocale = app.resources.configuration.locales[0]
        ThemeDelegateManager.setDelegate(ThemeDelegateImpl())
        SkTheme.install(app)
        ShiroikumaTheme.install(app)
        ShiroikumaComposeWidgets.install()
        access(true)
        listOf("Backups/shiroikuma-shizuku_2026-12-30_10-00-00.zip", "Backups/shiroikuma-shizuku_2026-12-31_09-12-44.zip", "Backups/readme.org", "Backups/old/a.zip",
            "Pictures/a.png", "Pictures/b.jpg", "Pictures/notes.txt", "Books/Basho (Smith) -- [227] (2019) 相撲 歴史.epub", "Books/Banzuke -- [227] (2021) 相撲.pdf", "Books/plain.zip")
            .forEach { File(root, it).apply { parentFile!!.mkdirs(); writeText("x") } }
        Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(0, 120, 90)) }.let { p -> File(root, "Pictures/a.png").outputStream().use { p.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        File("build/outputs/panels").mkdirs()
        // Robolectric's decoder aborts the process when a background thread is the first to use it
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(root, "Pictures/a.png")))
    }

    private fun access(given: Boolean) = Shadows.shadowOf(context.getSystemService(AppOpsManager::class.java))
        .setMode("android:manage_external_storage", android.os.Process.myUid(), context.packageName, if (given) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED)

    /**
     * What is read on other threads arrives between two looks at the main one. The window is drawn each time, as a phone does:
     * Compose lays out a list inside a box of fixed size with the next drawing, and Robolectric draws nothing by itself.
     */
    private fun settle() = repeat(12) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.takeIf { it.width > 0 && it.height > 0 }?.draw(Canvas(scratch))
        Thread.sleep(25)
    }

    private val scratch by lazy { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888) }

    private var opened: ActivityController<SkFileDialogActivity>? = null

    /** Compose's frame clock outlives a test: one that ends with a frame still asked for would leave the next ones standing still */
    @After fun close() {
        settle()
        opened?.run { pause().stop().destroy() }
        settle()
    }

    private fun open(intent: Intent): Activity = Robolectric.buildActivity(SkFileDialogActivity::class.java, intent).also { opened = it }.setup().get().also { settle() }

    private fun shoot(view: View, name: String) {
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture).apply { drawColor(Color.DKGRAY) })
        File("build/outputs/panels/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun decor() = ShadowDialog.getLatestDialog().window!!.decorView

    private fun roots(v: View): List<RootForTest> = (if (v is RootForTest) listOf(v) else emptyList()) + if (v is ViewGroup) (0 until v.childCount).flatMap { roots(v.getChildAt(it)) } else emptyList()

    private fun nodes(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { nodes(it) }

    private fun words(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun all() = roots(decor()).flatMap { nodes(it.semanticsOwner.rootSemanticsNode) }

    /** Waits for it: on a loaded machine the disk is read late */
    private fun node(what: String): SemanticsNode {
        val until = System.currentTimeMillis() + 10_000
        while (true) {
            all().firstOrNull { what in words(it) }?.let { return it }
            check(System.currentTimeMillis() < until) { "\"$what\" is not among ${all().flatMap(::words)}" }
            settle()
        }
    }

    private fun shootRead(name: String) {
        val until = System.currentTimeMillis() + 10_000
        val busy = listOf(R.string.sk_files_reading, R.string.sk_search_running).map { context.getString(it) }
        while (all().flatMap(::words).any { w -> busy.any { w.startsWith(it) } } && System.currentTimeMillis() < until) settle()
        shoot(decor(), name)
        check(System.currentTimeMillis() < until) { "Still reading: ${all().flatMap(::words)}" }
    }

    private fun tap(what: String) { node(what).let { generateSequence(it) { n -> n.parent }.firstNotNullOf { n -> n.config.getOrNull(SemanticsActions.OnClick) } }.action!!.invoke(); settle() }

    private fun type(field: String, text: String) { node(field).config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)); settle() }

    private fun picked(activity: Activity) = SkSaveFile(0).parseResult(Shadows.shadowOf(activity).resultCode, Shadows.shadowOf(activity).resultIntent)?.path

    private fun save() = SkSaveFile(R.string.sk_files_for_settings).createIntent(context, "shiroikuma-shizuku_settings_20261231_101500.json")

    private fun importing() = SkOpenFile(R.string.sk_files_for_import, SkFileKind.ZIP) { File(root, "Backups") }.createIntent(context, emptyArray())

    @Test fun saving() {
        val a = open(save()); shootRead("save"); tap(context.getString(R.string.sk_files_save))
        assertEquals(File(root, "shiroikuma-shizuku_settings_20261231_101500.json").path, picked(a))
    }

    @Test fun opening() {
        val a = open(importing()); tap("shiroikuma-shizuku_2026-12-31_09-12-44.zip"); shootRead("open"); tap(context.getString(R.string.sk_files_open))
        assertEquals(File(root, "Backups/shiroikuma-shizuku_2026-12-31_09-12-44.zip").path, picked(a))
    }

    @Test fun choosingADirectory() {
        val a = open(SkChooseDirectory(R.string.sk_files_for_rish) { File(root, "Backups") }.createIntent(context, null))
        shootRead("directory"); tap("old"); tap(context.getString(R.string.sk_files_use))
        assertEquals(File(root, "Backups/old").path, picked(a))
    }

    @Test fun choosingAPicture() { open(SkOpenPicture(R.string.sk_files_for_picture).createIntent(context, "image/*")); tap("Pictures"); shootRead("pictures") }

    @Test fun places() {
        open(importing()); tap(context.getString(R.string.sk_files_internal)); shootRead("places")
    }

    @Test fun found() {
        open(SkOpenFile(R.string.sk_files_for_app_restore, SkFileKind.ANY).createIntent(context, emptyArray()))
        tap(context.getString(R.string.sk_files_search_by)); type(context.getString(R.string.sk_search_field), "-- [227]"); shootRead("search")
    }

    @Test fun howToSearch() {
        open(importing()); tap(context.getString(R.string.sk_files_search_by)); tap(context.getString(R.string.sk_search_how)); shootRead("how")
    }

    @Test @Config(qualifiers = "ja-w412dp-h900dp-xxhdpi") fun savingInJapanese() { open(save()); shootRead("save_ja") }

    @Test @Config(qualifiers = "ja-w900dp-h800dp-xhdpi") fun openingWide() { open(importing()); shootRead("open_wide_ja") }

    @Test @Config(qualifiers = "w900dp-h400dp-xhdpi") fun openingLow() { open(importing()); shootRead("open_low") }

    /** Asked at the start of the app: “Not now” leaves Android's picker to the rest of this run, and nothing is stored */
    private fun atTheStart(name: String) {
        SkFileDialogActivity::class.java.getDeclaredField("settled").apply { isAccessible = true }.set(null, false)
        access(false); assertEquals(true, SkFileDialogActivity.wanted())
        val a = open(SkFileDialogActivity.asking(context)); shoot(decor(), name)
        tap(context.getString(R.string.sk_files_access_later)); assertEquals(true, a.isFinishing); assertEquals(false, SkFileDialogActivity.wanted())
        access(true); assertEquals(true, SkFileDialogActivity.wanted())
    }

    @Test fun askingAtTheStart() = atTheStart("access_start")

    @Test @Config(qualifiers = "ja-w340dp-h700dp-xxhdpi") fun askingAtTheStartNarrow() = atTheStart("access_start_ja")

    @Test fun onlyAStartByHandAsks() {
        val hand = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        assertEquals(listOf(true, false, false, false, true), listOf(hand, Intent(), null, Intent("af.shizuku.x"), Intent().putExtra(SkFileAccess.EXTRA_AFTER_FIRST_RUN, true)).map { SkFileAccess.byHand(it) })
    }

    /** A dialog over the screen keeps the question back; it comes when the screen has the focus again */
    @Test fun theQuestionWaitsForItsTurn() {
        access(false)
        val host = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)).setup()
        val a = host.get(); val ask = SkFileAccess(a); val next = { Shadows.shadowOf(a).nextStartedActivity?.component?.className }
        fun wait() = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        host.windowFocusChanged(false); ask.started(false); wait(); assertEquals(null, next())
        host.windowFocusChanged(true); ask.look(); wait(); assertEquals(SkFileDialogActivity::class.java.name, next())
        ask.look(); wait(); assertEquals(null, next())
        ask.started(true); wait(); assertEquals(null, next())
        access(true); ask.started(false); wait(); assertEquals(null, next())
        host.pause().stop().destroy()
    }

    @Test fun withoutTheAccess() { SkFileDialogActivity::class.java.getDeclaredField("settled").apply { isAccessible = true }.set(null, false); access(false); open(importing()); shoot(decor(), "access") }
}
