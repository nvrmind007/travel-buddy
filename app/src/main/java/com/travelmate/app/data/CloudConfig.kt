package com.travelmate.app.data

import android.content.Context
import org.json.JSONObject

/**
 * The one file that connects the app to XPLORE Cloud: app/src/main/assets/xplore_cloud.json.
 * Missing, broken or `enabled:false` means the cloud is OFF and the app works exactly as before.
 */
data class CloudConfig(
    val projectId: String,
    val apiKey: String,
    val appId: String,
    val senderId: String,
    val authDomain: String?,
    val workerUrl: String,
    /** Optional: PC address of the Firebase emulators (Android emulator: 10.0.2.2). For testing only. */
    val emulatorHost: String?,
    /** If true the app asks everyone to create an account (no guest mode). The owner decides later. Default false. */
    val requireAccount: Boolean = false,
) {
    companion object {
        const val ASSET = "xplore_cloud.json"

        /** Never throws. Returns null when the text is missing, not JSON, disabled or lacks a required value. */
        fun parse(text: String?): CloudConfig? {
            if (text.isNullOrBlank()) return null
            return try {
                val j = JSONObject(text)
                if (!j.optBoolean("enabled", false)) return null
                fun s(k: String) = j.optString(k, "").trim()
                val projectId = s("projectId"); val apiKey = s("apiKey"); val appId = s("appId"); val senderId = s("senderId")
                if (projectId.isEmpty() || apiKey.isEmpty() || appId.isEmpty() || senderId.isEmpty()) return null
                CloudConfig(
                    projectId, apiKey, appId, senderId,
                    s("authDomain").ifEmpty { null }, s("workerUrl"), s("emulatorHost").ifEmpty { null },
                    j.optBoolean("requireAccount", false),
                )
            } catch (e: Exception) { null }
        }

        @Volatile private var cached: CloudConfig? = null
        @Volatile private var loaded = false

        /** Reads the asset once. Null = cloud off. */
        fun load(ctx: Context): CloudConfig? {
            if (loaded) return cached
            val v = try {
                ctx.applicationContext.assets.open(ASSET).use { parse(it.readBytes().toString(Charsets.UTF_8)) }
            } catch (e: Exception) { null }
            cached = v; loaded = true
            return v
        }
    }
}
