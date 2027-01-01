package af.shizuku.manager.shiroikuma.files

import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import java.io.File

// The ways the app asks for a place on the disk: a file to save, a file to open, a directory. Each contract takes the place of
// the one of AndroidX that opens Android's picker, with the same input and the same answer, so that a call site of upstream's
// changes by that one line. Nothing else in the app may open a picker.
//
// The app's own dialog is shown where the app may see all files; where that was refused, Android's picker comes instead. What
// is handed over is an address that the content resolver opens: "file://…" from the dialog, "content://…" from the picker.

/** The kinds of file the app opens; without endings any file is taken. */
enum class SkFileKind(val endings: Set<String>, val mimes: Array<String>) {
    ANY(emptySet(), arrayOf("*/*")),
    JSON(setOf("json", "txt"), arrayOf("application/json", "*/*")),
    ZIP(setOf("zip"), arrayOf("application/zip", "application/octet-stream", "*/*")),
    ORG(setOf("org"), arrayOf("*/*")),
    FONT(setOf("ttf", "otf", "ttc"), arrayOf("font/*", "application/octet-stream", "*/*")),
    PICTURE(setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif"), arrayOf("image/*")),
}

/** What the dialog is asked: its form, the line that says what for, where it begins (null: where it was used last). */
abstract class SkFileContract<I> internal constructor(
    private val mode: SkFileMode,
    @StringRes private val what: Int,
    private val kind: SkFileKind = SkFileKind.ANY,
    private val start: (Context) -> File? = { null },
) : ActivityResultContract<I, Uri?>() {
    /** The name that is offered when a file is saved */
    protected open fun name(input: I): String = ""

    override fun createIntent(context: Context, input: I): Intent {
        val begin = start(context)
        return if (SkFileDialogActivity.wanted()) SkFileDialogActivity.intent(context, mode, context.getString(what), kind, name(input), begin?.path)
        else system(context, mode, kind, name(input), begin?.path)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        return intent.getStringExtra(SkFileDialogActivity.EXTRA_PATH)?.let { Uri.fromFile(File(it)) } ?: intent.data
    }

    internal companion object {
        /** Android's picker for the same question */
        fun system(context: Context, mode: SkFileMode, kind: SkFileKind, name: String, begin: String?): Intent = when (mode) {
            SkFileMode.DIRECTORY -> ActivityResultContracts.OpenDocumentTree().createIntent(context, SkFiles.begin(begin?.let { Uri.fromFile(File(it)) }))
            SkFileMode.OPEN -> ActivityResultContracts.OpenDocument().createIntent(context, kind.mimes)
            SkFileMode.SAVE -> ActivityResultContracts.CreateDocument(if (name.endsWith(".json")) "application/json" else "*/*").createIntent(context, name)
        }
    }
}

/** Opens one file. For `ActivityResultContracts.OpenDocument`; the types given to `launch` are not looked at, [kind] is. */
class SkOpenFile(@StringRes what: Int, kind: SkFileKind, start: (Context) -> File? = { null }) : SkFileContract<Array<String>>(SkFileMode.OPEN, what, kind, start)

/** Opens one picture. For `ActivityResultContracts.GetContent`. */
class SkOpenPicture(@StringRes what: Int) : SkFileContract<String>(SkFileMode.OPEN, what, SkFileKind.PICTURE)

/** Saves a file under the name given to `launch`. For `ActivityResultContracts.CreateDocument`. */
class SkSaveFile(@StringRes what: Int) : SkFileContract<String>(SkFileMode.SAVE, what) {
    override fun name(input: String): String = input
}

/** Chooses a directory. For `ActivityResultContracts.OpenDocumentTree`. */
class SkChooseDirectory(@StringRes what: Int, start: (Context) -> File? = { null }) : SkFileContract<Uri?>(SkFileMode.DIRECTORY, what, start = start)

object SkFileChoice {
    /** Asks from a place that is neither an activity nor a fragment, and so could not register the [contract] as it was made. */
    fun <I> ask(activity: ComponentActivity, contract: ActivityResultContract<I, Uri?>, input: I, onPicked: (Uri) -> Unit) {
        var launcher: ActivityResultLauncher<I>? = null
        launcher = activity.activityResultRegistry.register("sk_file_" + System.nanoTime(), contract) { uri ->
            launcher?.unregister()
            if (uri != null) onPicked(uri)
        }
        runCatching { launcher.launch(input) }.onFailure { launcher.unregister() }
    }

    /** The directory of the exported terminal files, whichever way it was chosen; null without one. */
    fun exportedTo(): File? =
        af.shizuku.manager.utils.EnvironmentUtils.resolveExportedPath("")?.let { File(it.trimEnd('/').ifEmpty { "/" }) }

    /** The directory of the UI page's backups */
    fun backups(context: Context): File? = ShiroikumaUiPrefs.getString(context, ShiroikumaUiPrefs.KEY_EXPORT_DIR).takeIf { it.isNotBlank() }?.let { File(it) }
}
