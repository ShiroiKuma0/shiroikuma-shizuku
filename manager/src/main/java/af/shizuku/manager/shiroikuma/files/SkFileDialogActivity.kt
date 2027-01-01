package af.shizuku.manager.shiroikuma.files

import af.shizuku.core.ui.AppActivity
import af.shizuku.core.ui.compose.AppTheme
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.skRole
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import java.io.File

/**
 * Carries the file dialog ([SkFileDialog]) over whatever screen asked for it, View or Compose; opened by the contracts of
 * SkFileChoice.kt alone. It is see-through itself. Without the access to all files it asks for that, once in a run of the app:
 * where it is refused, Android's picker comes until the next start. At a start by hand ([SkFileAccess]) it only asks.
 */
class SkFileDialogActivity : AppActivity() {
    private val mode by lazy { SkFileMode.valueOf(intent.getStringExtra(EXTRA_MODE)!!) }
    private val kind by lazy { SkFileKind.valueOf(intent.getStringExtra(EXTRA_KIND)!!) }
    private val onlyAsks by lazy { intent.getBooleanExtra(EXTRA_ONLY_ASKS, false) }
    private val name by lazy { intent.getStringExtra(EXTRA_NAME).orEmpty() }
    private val begin by lazy { intent.getStringExtra(EXTRA_BEGIN) }

    private var allowed by mutableStateOf(false)

    /** The system's page of the access was opened; the app has left the front since */
    private var asked = false
    private var away = false

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == RESULT_OK && uri != null) {
            // the right to it is this activity's, and it ends with it unless it is handed on
            var flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            if (mode == SkFileMode.DIRECTORY) {
                flags = flags or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            }
            setResult(RESULT_OK, Intent().setData(uri).addFlags(flags and (result.data!!.flags or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)))
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        SkRoles.attach(this)
        SkTagStore.load(this)
        allowed = SkFiles.allowed
        if (onlyAsks) {
            settled = true
            if (allowed) { finish(); return }
        }
        setContent {
            AppTheme {
                if (allowed) {
                    SkFileDialog(mode, begin?.let { File(it) }, what = intent.getStringExtra(EXTRA_WHAT).orEmpty(), kind = kind, name = name, onDismiss = { finish() }) { dir, names, _ ->
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_PATH, (names.firstOrNull()?.let { File(dir, it) } ?: dir).path))
                        finish()
                    }
                } else {
                    SkDialog(
                        onDismiss = { if (onlyAsks) refuse() else finish() }, wide = true, title = stringResource(R.string.sk_files_access), icon = Icons.Rounded.Folder, iconTint = skRole(SkRole.FILE_DIRECTORY),
                        buttons = {
                            SkPill(stringResource(if (onlyAsks) R.string.sk_files_access_later else R.string.sk_files_access_no)) { refuse() }
                            SkPill(stringResource(R.string.sk_files_access_yes), main = true, opens = true) { asked = true; away = false; if (!SkFiles.openSettings(this)) refuse() }
                        },
                    ) { Text(stringResource(R.string.sk_files_access_why)) }
                }
            }
        }
    }

    private fun refuse() {
        asked = false
        settled = true
        if (onlyAsks) { finish(); return }
        runCatching { picker.launch(SkFileContract.system(this, mode, kind, name, begin)) }.onFailure { finish() }
    }

    override fun onPause() {
        super.onPause()
        if (asked) away = true
    }

    override fun onResume() {
        super.onResume()
        // the page says nothing itself: whether the access was given is seen on the way back
        if (!asked || !away) return
        asked = false
        if (!SkFiles.allowed) refuse() else if (onlyAsks) finish() else allowed = true
    }

    companion object {
        internal const val EXTRA_PATH = "sk_file_path"
        private const val EXTRA_MODE = "sk_file_mode"
        private const val EXTRA_WHAT = "sk_file_what"
        private const val EXTRA_KIND = "sk_file_kind"
        private const val EXTRA_NAME = "sk_file_name"
        private const val EXTRA_BEGIN = "sk_file_begin"

        private const val EXTRA_ONLY_ASKS = "sk_file_only_asks"

        /** It was asked in this run of the app: without the access Android's picker comes from now on. The next start asks again */
        @Volatile private var settled = false

        /** Whether this activity is to be opened, and not Android's picker */
        internal fun wanted(): Boolean = SkFiles.allowed || (SkFiles.askable && !settled)

        /** Only the question about the access, for the start of the app */
        internal fun asking(context: Context): Intent = Intent(context, SkFileDialogActivity::class.java).putExtra(EXTRA_ONLY_ASKS, true)

        internal fun intent(context: Context, mode: SkFileMode, what: String, kind: SkFileKind, name: String, begin: String?): Intent =
            Intent(context, SkFileDialogActivity::class.java).putExtra(EXTRA_MODE, mode.name).putExtra(EXTRA_WHAT, what).putExtra(EXTRA_KIND, kind.name)
                .putExtra(EXTRA_NAME, name).putExtra(EXTRA_BEGIN, begin)
    }
}
