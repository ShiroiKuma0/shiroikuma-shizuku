package af.shizuku.manager.shiroikuma.files

import android.content.Context
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * The tag list: an Org file that all of 白い熊's apps share ([SkTagList] reads it); its path is a setting of the UI page. This
 * app only reads it. Without it the search works, but other words do not find a tag.
 */
object SkTagStore {
    private const val PATH = ShiroikumaUiPrefs.PANEL_STATE_PREFIX + "tag_list"
    var path by mutableStateOf("")
        private set

    private var kept: List<SkTag> = emptyList()
    private var keptOf = ""

    private fun prefs(context: Context) = ShiroikumaUiPrefs.prefs(context)

    fun load(context: Context) { path = prefs(context).getString(PATH, "").orEmpty() }

    fun store(context: Context, to: String) { path = to; prefs(context).edit().putString(PATH, to).apply() }

    /** The tags of the list, read again when the file has changed; empty without one. Not for the main thread. */
    @Synchronized
    fun tags(): List<SkTag> {
        val file = File(path.ifEmpty { return emptyList() })
        val state = "$path|${file.length()}|${file.lastModified()}"
        if (state != keptOf) { kept = runCatching { SkTagList.parse(file.readText()) }.getOrDefault(emptyList()); keptOf = state }
        return kept
    }
}
