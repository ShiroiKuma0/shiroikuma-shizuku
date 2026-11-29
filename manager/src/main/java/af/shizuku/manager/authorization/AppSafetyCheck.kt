package af.shizuku.manager.authorization

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest

/**
 * The quick safety check shown when an app asks for Shizuku+ access: where it came from, who
 * signed it, and (if the user added a key) what VirusTotal and Pithus know about its APK.
 *
 * Only the APK's SHA-256 leaves the device, and only to the services the user turned on.
 * Nothing is uploaded, and an app nobody has seen is reported as unknown, not as safe.
 */
object AppSafetyCheck {
    data class LocalInfo(
        /** Installer package, or null when Android doesn't know (sideloaded via adb, etc). */
        val installer: String?,
        val installerLabel: String?,
        val signerSha256: String?,
        val firstInstallTime: Long,
        val apkPath: String?,
    )

    sealed class Verdict {
        /** Scanned, and no engine flags it. */
        data class Clean(
            val engines: Int,
        ) : Verdict()

        data class Flagged(
            val detections: Int,
            val engines: Int,
            /** A known malware family name, when the service has one. */
            val family: String? = null,
        ) : Verdict()

        /** The service has never seen this exact APK. */
        object Unknown : Verdict()

        /** The service said the key is wrong. */
        object BadKey : Verdict()

        /** Offline, timed out, or an unexpected answer. */
        object Unavailable : Verdict()
    }

    private val json = Json { ignoreUnknownKeys = true }
    
    fun localInfo(
        context: Context,
        packageName: String,
    ): LocalInfo? {
        val pm = context.packageManager
        val info =
            runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(
                    packageName,
                    if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES,
                )
            }.getOrNull() ?: return null
        val installer =
            runCatching {
                if (Build.VERSION.SDK_INT >= 30) {
                    pm.getInstallSourceInfo(packageName).installingPackageName
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstallerPackageName(packageName)
                }
            }.getOrNull()
        val installerLabel =
            installer?.let { pkg ->
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            }
        val cert =
            if (Build.VERSION.SDK_INT >= 28) {
                info.signingInfo?.apkContentsSigners?.firstOrNull()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()
            }
        return LocalInfo(
            installer = installer,
            installerLabel = installerLabel,
            signerSha256 = cert?.toByteArray()?.let { sha256Hex(it) },
            firstInstallTime = info.firstInstallTime,
            apkPath = info.applicationInfo?.sourceDir,
        )
    }

    enum class Source { STORE, OPEN_SOURCE_STORE, FILE, OTHER_APP, UNKNOWN }

    private val STORES = setOf("com.android.vending", "com.sec.android.app.samsungapps", "com.amazon.venezia", "com.huawei.appmarket", "com.xiaomi.market", "com.heytap.market", "com.oppo.market")
    private val OPEN_SOURCE_STORES =
        setOf(
            "org.fdroid.fdroid",
            "org.fdroid.basic",
            "com.looker.droidify",
            "com.machiav3lli.fdroid",
            "in.sunilpaulmathew.izzyondroid",
            "dev.imranr.obtainium",
            "dev.imranr.obtainium.fdroid",
            "com.aurora.store",
            "org.gdroid.gdroid",
        )
    private val FILE_INSTALLERS = setOf("com.google.android.packageinstaller", "com.android.packageinstaller", "com.samsung.android.packageinstaller")

    fun source(installer: String?): Source =
        when {
            installer == null -> Source.UNKNOWN
            installer in STORES -> Source.STORE
            installer in OPEN_SOURCE_STORES || installer.startsWith("dev.imranr.obtainium") -> Source.OPEN_SOURCE_STORE
            installer in FILE_INSTALLERS -> Source.FILE
            else -> Source.OTHER_APP
        }

    fun sha256Of(file: File): String? =
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().toHex()
        }.getOrNull()

    // FORK (no phone-home): upstream sent the SHA-256 of the requesting app's APK to VirusTotal
    // and to beta.pithus.org from here. Both lookups are disabled, exactly like VirusTotalClient
    // and PithusClient: no connection is made, and the caller is told the service is unavailable.
    // The on-device part of the check (installer, signer, install age) is untouched.
    @Suppress("UNUSED_PARAMETER")
    fun virusTotal(
        apiKey: String,
        sha256: String,
    ): Verdict = Verdict.Unavailable

    @Suppress("UNUSED_PARAMETER")
    fun pithus(
        apiKey: String,
        sha256: String,
    ): Verdict = Verdict.Unavailable

    internal fun parseVirusTotal(body: String): Verdict? =
        runCatching {
            val stats =
                json
                    .parseToJsonElement(body)
                    .jsonObject["data"]!!
                    .jsonObject["attributes"]!!
                    .jsonObject["last_analysis_stats"]!!
                    .jsonObject
            verdictFromStats(stats, family = null)
        }.getOrNull()

    internal fun parsePithus(body: String): Verdict? =
        runCatching {
            val report = json.parseToJsonElement(body).jsonObject["report"]!!.jsonObject
            val family =
                (report["malware_bazaar"] as? JsonObject)
                    ?.let { it["signature"]?.jsonPrimitive?.contentOrNull }
                    ?.takeIf { it.isNotBlank() }
            val stats = report["vt"] as? JsonObject
            when {
                stats != null -> verdictFromStats(stats, family)
                family != null -> Verdict.Flagged(1, 1, family)
                // Analyzed by Pithus, but no scanner results to count.
                else -> Verdict.Unknown
            }
        }.getOrNull()

    private fun verdictFromStats(
        stats: JsonObject,
        family: String?,
    ): Verdict {
        fun n(key: String) = stats[key]?.jsonPrimitive?.intOrNull ?: 0
        val detections = n("malicious") + n("suspicious")
        val engines = detections + n("undetected") + n("harmless")
        return when {
            detections > 0 || family != null -> Verdict.Flagged(detections, engines, family)
            engines == 0 -> Verdict.Unknown
            else -> Verdict.Clean(engines)
        }
    }

    private fun sha256Hex(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
