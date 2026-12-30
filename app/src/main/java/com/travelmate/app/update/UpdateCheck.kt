package com.travelmate.app.update

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.travelmate.app.BuildConfig
import com.travelmate.app.docs.PrivateNotif
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Optional "a new version is available" notice. OFF until the traveller turns it on in Settings > App updates (or presses Check now).
 * The only thing sent is one plain request to GitHub for this project's latest release page (so GitHub sees an IP address, nothing about
 * you or the phone). Nothing is downloaded or installed by itself: the notice opens the release page and the traveller chooses.
 * Not present in builds made for Google Play (they update through Play).
 */
object UpdateCheck {
    const val OWNER = "nvrmind007"
    const val REPO = "travel-buddy"
    private const val API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    private const val PREFS = "tm_update"
    private const val WORK = "tm-update-check"
    private const val CHANNEL = "updates_p"
    private const val NOTIF = 4101

    val available: Boolean get() = BuildConfig.SELF_UPDATE_CHECK

    sealed class Result {
        data object UpToDate : Result()
        data class Newer(val tag: String, val url: String) : Result()
        data class Failed(val why: String) : Result()
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = available && prefs(ctx).getBoolean("auto", false)

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("auto", on).apply()
        syncSchedule(ctx)
    }

    /** Called at app start and when the switch changes: one quiet daily job while it is on, no job at all while it is off. */
    fun syncSchedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx.applicationContext)
        if (!enabled(ctx)) { wm.cancelUniqueWork(WORK); return }
        wm.enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        )
    }

    /** Asks GitHub once. Runs off the main thread. */
    suspend fun check(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000
                c.readTimeout = 10_000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "TravelBuddy")
                when (c.responseCode) {
                    200 -> {
                        val body = c.inputStream.bufferedReader().use { it.readText().take(200_000) }
                        val read = UpdateLogic.readRelease(body) ?: return@runCatching Result.Failed("The answer was not understood.")
                        val (tag, url) = read
                        if (UpdateLogic.isNewer(tag, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE) && UpdateLogic.safeUrl(url, OWNER, REPO)) Result.Newer(tag, url) else Result.UpToDate
                    }
                    404 -> Result.UpToDate          // no release published yet
                    else -> Result.Failed("The update page answered with an error (${c.responseCode}).")
                }
            } finally {
                c.disconnect()
            }
        }.getOrElse { Result.Failed("Could not reach the update page. Check your connection.") }
    }

    /** Shows the notice once per version (never repeats the same one). */
    fun notifyIfNew(ctx: Context, r: Result.Newer): Boolean {
        val app = ctx.applicationContext
        val p = prefs(app)
        if (p.getString("notified", "") == r.tag) return false
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return false
        PrivateNotif.ensureChannel(app, CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
        val open = PendingIntent.getActivity(
            app, 43, Intent(Intent.ACTION_VIEW, Uri.parse(r.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            NOTIF,
            PrivateNotif.builder(app, CHANNEL, android.R.drawable.stat_sys_download_done, "An app update")
                .setContentTitle("A new version of Travel Buddy is available")
                .setContentText("Version ${r.tag.trimStart('v', 'V')}. Tap to open the download page.")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT).setAutoCancel(true).setContentIntent(open).build(),
        )
        p.edit().putString("notified", r.tag).apply()
        return true
    }
}

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!UpdateCheck.enabled(applicationContext)) return Result.success()     // switched off meanwhile
        (UpdateCheck.check() as? UpdateCheck.Result.Newer)?.let { UpdateCheck.notifyIfNew(applicationContext, it) }
        return Result.success()
    }
}
