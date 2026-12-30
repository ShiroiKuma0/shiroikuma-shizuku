package af.shizuku.manager.shiroikuma.filters

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Which installed packages are 白い熊's own apps — what 族 shows. An app says so itself: its manifest
 * declares the family's automation contract. One that does not carry it yet is known by its
 * package name.
 */
object SisterApps {
    private const val PREFIX = "shiroikuma."
    private const val CONTRACT = "shiroikuma.automation.contract"

    @Volatile
    private var declared: Set<String> = emptySet()

    fun isSister(packageName: String?): Boolean =
        packageName != null && (packageName.startsWith(PREFIX) || packageName in declared)

    /** Reads the manifests of the installed packages; call it once when a screen opens */
    suspend fun load(context: Context) {
        val app = context.applicationContext
        val found =
            withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    app.packageManager
                        .getInstalledApplications(PackageManager.GET_META_DATA)
                        .filter { it.metaData?.containsKey(CONTRACT) == true }
                        .mapTo(HashSet()) { it.packageName }
                }.getOrNull()
            }
        if (found != null) declared = found
    }
}
