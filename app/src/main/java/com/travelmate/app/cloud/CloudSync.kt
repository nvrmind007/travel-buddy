package com.travelmate.app.cloud

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.travelmate.app.BuildConfig
import com.travelmate.app.data.CloudConfig
import com.travelmate.app.data.CloudKeys
import com.travelmate.app.data.CloudStore
import com.travelmate.app.data.EntitlementStore
import com.travelmate.app.data.InboxItem
import com.travelmate.app.logic.AccountRules
import com.travelmate.app.logic.CloudLogic
import com.travelmate.app.logic.CloudUser
import com.travelmate.app.ui.TripState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CloudResult(val ok: Boolean, val message: String)

/**
 * XPLORE Cloud sync on the phone. Everything here is OFF unless (1) assets/xplore_cloud.json exists and is enabled AND (2) the user
 * has created an account and verified the email (see AccountManager). A guest never touches Firebase.
 * The signed-in Firebase uid is the key: users/{uid}, devices/{uid}, inbox/{uid}/items.
 */
class CloudSync private constructor(private val app: Context) {
    val store = CloudStore(app)
    private val entitlement = EntitlementStore(app)

    /** True when a cloud config file is present and enabled. */
    val available: Boolean get() = CloudConfig.load(app) != null
    /** Signed in. */
    val consent: Boolean get() = store.consent && store.signedIn
    /** Signed in and email verified: the only state in which sync runs. */
    val ready: Boolean get() = available && consent && store.emailVerified

    private fun nowMs() = System.currentTimeMillis()

    private fun DocumentSnapshot.ms(field: String): Long? = when (val v = get(field)) {
        is Timestamp -> v.toDate().time
        is Number -> v.toLong()
        else -> null
    }

    private fun country(): String = TripState(app).homeCountry.ifBlank { Locale.getDefault().country }.uppercase()

    /** Pulls my account record (tier, member until, revoked), inbox, announcements and app info. [notifyNew] posts a notification for unseen items. */
    suspend fun syncNow(notifyNew: Boolean = false): CloudResult {
        if (!available) return CloudResult(false, "XPLORE Cloud is not switched on for this version of the app yet.")
        if (!consent) return CloudResult(false, "Please sign in to your XPLORE account first.")
        if (!store.emailVerified) return CloudResult(false, "Please verify your email first. We sent you a link.")
        var firstError: String? = null
        fun fail(e: Exception) { if (firstError == null) firstError = AccountRules.friendlyAuthError(e::class.java.simpleName + " " + (e.message ?: "")) }
        try {
            withContext(Dispatchers.IO) {
                val user = Fb.auth(app).currentUser
                if (user == null) { firstError = "You were signed out. Please sign in again."; return@withContext }
                val uid = user.uid
                val db = Fb.db(app)

                // 1. my account record: the source of truth for membership
                try {
                    val d = db.collection("users").document(uid).get().await()
                    if (d.exists()) {
                        val revoked = d.getBoolean("revoked") == true
                        val cu = CloudUser(uid, d.getString("name") ?: store.displayName, d.getString("tier") ?: "EXPLORER",
                            d.getLong("memberUntil") ?: 0L, revoked, EntitlementStore.todayEpochDay())
                        store.cloudUser = cu
                        // a revoked person loses an offline code too, from this sync on
                        if (revoked) entitlement.savedMemberId()?.let { entitlement.markRevoked(it) }
                        runCatching { db.collection("users").document(uid).update("lastSeenAt", FieldValue.serverTimestamp()).await() }
                    } else {
                        // first sync after an offline sign-up: create the plain Explorer record now
                        db.collection("users").document(uid).set(mapOf(
                            "name" to store.displayName, "email" to store.email, "tier" to "EXPLORER", "memberUntil" to 0, "revoked" to false,
                            "createdAt" to FieldValue.serverTimestamp(), "lastSeenAt" to FieldValue.serverTimestamp(),
                            "termsAcceptedAt" to Timestamp(java.util.Date(store.termsAt.takeIf { it > 0 } ?: nowMs())),
                            "privacyAcceptedAt" to Timestamp(java.util.Date(store.privacyAt.takeIf { it > 0 } ?: nowMs())),
                        )).await()
                    }
                } catch (e: Exception) { fail(e) }
                val member = entitlement.tier() == com.travelmate.app.logic.Tier.MEMBER

                // 2. push token and topics
                var token = store.fcmToken
                try {
                    val m = FirebaseMessaging.getInstance().also { it.isAutoInitEnabled = true }
                    token = m.token.await(); store.fcmToken = token
                    val want = CloudLogic.topics(member, country())
                    val have = store.topics
                    (have - want).forEach { m.unsubscribeFromTopic(it).await() }
                    (want - have).forEach { m.subscribeToTopic(it).await() }
                    store.topics = want
                } catch (e: Exception) { fail(e) }

                // 3. device record: public key + push address only
                try { registerDevice(uid, token) } catch (e: Exception) { fail(e) }

                // 4. my inbox
                try {
                    val snap = db.collection("inbox").document(uid).collection("items").whereEqualTo("status", "new").get().await()
                    val fresh = snap.documents.mapNotNull { d ->
                        val kind = d.getString("kind") ?: return@mapNotNull null
                        val cipher = d.getString("cipher") ?: return@mapNotNull null
                        if (kind !in setOf("TRIP", "MESSAGE", "DOC")) return@mapNotNull null
                        InboxItem(d.id, kind, d.getString("title") ?: "", cipher, d.ms("createdAt") ?: 0L, d.ms("expiresAt"), "new")
                    }.filter { CloudLogic.itemLive(it.expiresAt, nowMs()) }
                    val freshIds = fresh.map { it.id }.toSet()
                    val kept = store.items.filter { it.status != "new" && it.id !in freshIds }
                    store.items = (kept + fresh).sortedBy { it.createdAt }
                    if (notifyNew) fresh.filter { it.id !in store.seenIds }.forEach {
                        notifyUser(it.id.hashCode(), if (it.kind == "TRIP") "XPLORE sent you a trip" else "New message from XPLORE", it.title, "inbox")
                    }
                    store.seenIds = store.seenIds + freshIds
                } catch (e: Exception) { fail(e) }

                // 5. announcements
                try {
                    val snap = db.collection("broadcasts").orderBy("createdAt", Query.Direction.DESCENDING).limit(30).get().await()
                    store.broadcasts = snap.documents.map { d ->
                        CloudLogic.Broadcast(d.id, d.getString("title") ?: "", d.getString("body") ?: "", d.getString("audience") ?: "ALL",
                            d.getString("country") ?: "", d.ms("createdAt") ?: 0L, d.ms("expiresAt"))
                    }
                } catch (e: Exception) { fail(e) }

                // 6. app info
                try {
                    val d = db.collection("appconfig").document("current").get().await()
                    if (d.exists()) store.appConfig = CloudLogic.AppConfig(
                        (d.getLong("latestVersionCode") ?: 0L).toInt(), d.getString("latestVersionName") ?: "",
                        (d.getLong("minVersionCode") ?: 0L).toInt(), d.getString("apkUrl") ?: "", d.getString("notes") ?: "",
                        (d.getLong("contentVersion") ?: 0L).toInt(), d.getString("contentUrl") ?: "",
                    )
                } catch (e: Exception) { fail(e) }
            }
        } catch (e: Exception) { fail(e) }
        val err = firstError
        return if (err == null) {
            store.lastSync = nowMs(); store.lastError = ""
            CloudResult(true, "Up to date.")
        } else {
            store.lastError = err
            if (err.contains("internet")) enqueueWhenOnline(app)
            CloudResult(false, err)
        }
    }

    private suspend fun registerDevice(uid: String, token: String) {
        val pub = CloudKeys.publicKeyB64(app)
        val sig = (uid + pub + token + BuildConfig.VERSION_CODE).hashCode().toString()
        val p = app.getSharedPreferences("xplore_cloud_state", Context.MODE_PRIVATE)
        if (token.isEmpty()) return
        if (p.getString("reg_sig", "") == sig && nowMs() - p.getLong("reg_at", 0L) < TimeUnit.DAYS.toMillis(7)) return
        Fb.db(app).collection("devices").document(uid).set(
            mapOf(
                "publicKey" to pub, "fcmToken" to token, "platform" to "android",
                "appVersion" to BuildConfig.VERSION_CODE, "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
        p.edit().putString("reg_sig", sig).putLong("reg_at", nowMs()).apply()
    }

    /** Tells the cloud the item was accepted or dismissed (the only field the app may change). */
    suspend fun setItemStatus(itemId: String, status: String): Boolean {
        store.setItemStatus(itemId, status)
        if (!ready) return false
        return try {
            withContext(Dispatchers.IO) {
                val uid = Fb.auth(app).currentUser?.uid ?: return@withContext false
                Fb.db(app).collection("inbox").document(uid).collection("items").document(itemId).update("status", status).await()
                true
            }
        } catch (e: Exception) { false }
    }

    /** Called by the FCM service when a new token arrives. Registration is redone by the next sync. */
    fun onNewToken(token: String) {
        store.fcmToken = token
        if (ready) enqueueWhenOnline(app)
    }

    /** Enquiry for the Plan your journey screen. Needs an account and the person's own consent. */
    internal suspend fun submitLead(name: String, phone: String, destination: String, message: String, consent: Boolean): CloudResult {
        CloudLogic.validateLead(name, phone, destination, message, consent)?.let { return CloudResult(false, it) }
        if (!available) return CloudResult(false, "XPLORE cannot take requests inside the app yet. Please use the contact button instead.")
        if (!store.signedIn) return CloudResult(false, "Please create a free account (or sign in) to send your request.")
        return try {
            withContext(Dispatchers.IO) {
                Fb.db(app).collection("leads").add(
                    mapOf(
                        "name" to name.trim(), "phone" to phone.trim(), "destination" to destination.trim(), "message" to message.trim(),
                        "consent" to true, "createdAt" to FieldValue.serverTimestamp(), "source" to "app",
                    ),
                ).await()
            }
            CloudResult(true, "Sent. XPLORE will contact you soon.")
        } catch (e: Exception) { CloudResult(false, AccountRules.friendlyAuthError(e::class.java.simpleName + " " + (e.message ?: ""))) }
    }

    // ---------------------------------------------------------------- notifications
    fun notifyUser(id: Int, title: String, body: String, open: String) {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "XPLORE updates", NotificationManager.IMPORTANCE_DEFAULT))
        val launch = (app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN, open)
        }
        val pi = PendingIntent.getActivity(app, id, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title.ifBlank { "XPLORE" }).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true).setContentIntent(pi).build()
        runCatching { nm.notify(id, n) }
    }

    companion object {
        const val CHANNEL = "xplore_updates"
        /** Intent extra the parent reads in MainActivity: "inbox" means open the Inbox screen. */
        const val EXTRA_OPEN = "open"
        private const val PERIODIC = "xplore_cloud_periodic"
        private const val ONCE = "xplore_cloud_once"

        @Volatile private var inst: CloudSync? = null
        fun get(ctx: Context): CloudSync = inst ?: synchronized(this) { inst ?: CloudSync(ctx.applicationContext).also { inst = it } }

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every 6 hours, only with internet. Cheap, and no foreground service. */
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CloudSyncWorker>(6, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }

        fun cancel(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(ctx).cancelUniqueWork(ONCE)
        }

        /** One sync as soon as there is internet (after a failed try, a new token or a push). */
        fun enqueueWhenOnline(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                ONCE, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<CloudSyncWorker>().setConstraints(online).build(),
            )
        }

        /** Call from app start: cheap, does nothing for guests or when the cloud is off. Also keeps the 6-hourly schedule alive. */
        fun onAppStart(ctx: Context) {
            val c = get(ctx)
            if (c.ready) { schedule(ctx); enqueueWhenOnline(ctx) }
        }
    }
}

class CloudSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = CloudSync.get(applicationContext)
        if (!c.ready) return Result.success()
        c.syncNow(notifyNew = true)
        return Result.success()
    }
}

/** For the Plan your journey screen: `CloudSync.get(ctx).sendLead(...)`. Needs a signed-in account. */
suspend fun CloudSync.sendLead(name: String, phone: String, destination: String, message: String, consent: Boolean): CloudResult =
    submitLead(name, phone, destination, message, consent)
