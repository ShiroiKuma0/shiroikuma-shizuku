package af.shizuku.manager.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import timber.log.Timber

/**
 * FORK: neutered. Does nothing, contacts nobody.
 *
 * Upstream ran this as a 24-hourly periodic [androidx.work.PeriodicWorkRequest] that fetched
 * the app database (since r3424 `app_context_db.json`, the same file now bundled as an asset and
 * still used here) from the upstream author's GitHub repo over plain
 * [java.net.HttpURLConnection], sending a `Shizuku+/<version>` User-Agent plus ETag /
 * If-Modified-Since headers on every cycle. That is a recurring automatic call-out from
 * 白い熊's device, so it is gone: no URL, no fetch, no scheduling.
 *
 * The class is kept (rather than deleted) as a deliberate tripwire — [schedule] now *cancels*
 * the work instead of enqueuing it, so if an upstream rebase restores the
 * `RemoteDbSyncWorker.schedule(this)` call in `ShizukuApplication`, the result is still zero
 * network traffic, and any job left enqueued by an older build is torn down.
 *
 * This app sends nothing anywhere. See CLAUDE.md, "No phone-home".
 */
class RemoteDbSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    companion object {
        private const val WORK_NAME = "remote_app_db_sync"

        /**
         * Kept only so upstream call sites keep compiling (r3424 moved "Update app database" to
         * About and made it call [sync]). Same three cases as upstream's type; nothing here can
         * produce [Updated] or [Failed], because nothing here fetches.
         */
        sealed interface SyncResult {
            data class Updated(
                val apps: Int,
            ) : SyncResult

            data object UpToDate : SyncResult

            data class Failed(
                val retry: Boolean,
            ) : SyncResult
        }

        /**
         * Inert: contacts nobody and changes nothing. The bundled `app_context_db.json` asset is the
         * whole database in this fork; the caller's row should say the update is disabled.
         */
        @Suppress("RedundantSuspendModifier")
        suspend fun sync(): SyncResult = SyncResult.UpToDate

        /** Cancels any previously-enqueued sync instead of scheduling one. */
        fun schedule(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
            Timber.d("RemoteDbSync: disabled in this fork — nothing scheduled")
        }
    }

    override suspend fun doWork(): Result {
        Timber.d("RemoteDbSync: disabled in this fork — no-op")
        return Result.success()
    }
}
