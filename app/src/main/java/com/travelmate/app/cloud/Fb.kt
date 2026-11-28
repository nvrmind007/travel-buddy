package com.travelmate.app.cloud

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.travelmate.app.data.CloudConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The only place Firebase is started. Called lazily (never at app start), by hand from assets/xplore_cloud.json. */
internal object Fb {
    @Synchronized
    fun init(ctx: Context): FirebaseApp {
        val app = ctx.applicationContext
        val cfg = CloudConfig.load(app) ?: throw IllegalStateException("XPLORE Cloud is not set up yet.")
        FirebaseApp.getApps(app).firstOrNull()?.let { return it }
        val opts = FirebaseOptions.Builder()
            .setProjectId(cfg.projectId).setApiKey(cfg.apiKey).setApplicationId(cfg.appId).setGcmSenderId(cfg.senderId)
            .build()
        val fa = FirebaseApp.initializeApp(app, opts)
        if (cfg.emulatorHost != null) {
            runCatching { FirebaseFirestore.getInstance(fa).useEmulator(cfg.emulatorHost, 8080) }
            runCatching { FirebaseAuth.getInstance(fa).useEmulator(cfg.emulatorHost, 9099) }
        }
        return fa
    }

    fun db(ctx: Context): FirebaseFirestore = FirebaseFirestore.getInstance(init(ctx))
    fun auth(ctx: Context): FirebaseAuth = FirebaseAuth.getInstance(init(ctx))
}

internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}
