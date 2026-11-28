package com.travelmate.app.data

import android.content.Context
import android.util.Base64
import com.travelmate.app.logic.CloudCrypto
import com.travelmate.app.logic.CloudLogic
import com.travelmate.app.logic.CloudUser
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyPair

/** One inbox item as cached on the phone. [cipher] is still locked. */
data class InboxItem(
    val id: String, val kind: String, val title: String, val cipher: String,
    val createdAt: Long, val expiresAt: Long?, val status: String,
)

/** The consent flag, last sync time, seen ids and the cached lists (so the Inbox works offline). Private prefs file, nothing secret in it. */
class CloudStore(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("xplore_cloud_state", Context.MODE_PRIVATE)

    var consent: Boolean
        get() = p.getBoolean("consent", false)
        set(v) { p.edit().putBoolean("consent", v).apply() }

    // ---- account (no password is ever stored here; Firebase keeps the sign-in) ----
    var uid: String
        get() = p.getString("uid", "") ?: ""
        set(v) { p.edit().putString("uid", v).apply() }
    var email: String
        get() = p.getString("email", "") ?: ""
        set(v) { p.edit().putString("email", v).apply() }
    var displayName: String
        get() = p.getString("display_name", "") ?: ""
        set(v) { p.edit().putString("display_name", v).apply() }
    var emailVerified: Boolean
        get() = p.getBoolean("verified", false)
        set(v) { p.edit().putBoolean("verified", v).apply() }
    /** Terms and privacy acceptance times (ms) kept until they are written to users/{uid}. */
    var termsAt: Long
        get() = p.getLong("terms_at", 0L)
        set(v) { p.edit().putLong("terms_at", v).apply() }
    var privacyAt: Long
        get() = p.getLong("privacy_at", 0L)
        set(v) { p.edit().putLong("privacy_at", v).apply() }

    /** The cached users/{uid} (tier, memberUntil, revoked) used by EntitlementStore, also offline. */
    var cloudUser: CloudUser?
        get() {
            val u = uid
            if (u.isEmpty() || !p.contains("cu_tier")) return null
            return CloudUser(u, p.getString("cu_name", "") ?: "", p.getString("cu_tier", "EXPLORER") ?: "EXPLORER",
                p.getLong("cu_until", 0L), p.getBoolean("cu_revoked", false), p.getLong("cu_day", 0L))
        }
        set(v) {
            val e = p.edit()
            if (v == null) e.remove("cu_tier").remove("cu_name").remove("cu_until").remove("cu_revoked").remove("cu_day")
            else e.putString("cu_tier", v.tier).putString("cu_name", v.name).putLong("cu_until", v.memberUntil)
                .putBoolean("cu_revoked", v.revoked).putLong("cu_day", v.syncedDay)
            e.apply()
        }

    val signedIn: Boolean get() = uid.isNotEmpty()

    var lastSync: Long
        get() = p.getLong("last_sync", 0L)
        set(v) { p.edit().putLong("last_sync", v).apply() }

    var lastError: String
        get() = p.getString("last_error", "") ?: ""
        set(v) { p.edit().putString("last_error", v).apply() }

    var fcmToken: String
        get() = p.getString("fcm_token", "") ?: ""
        set(v) { p.edit().putString("fcm_token", v).apply() }

    /** Topics currently subscribed, so they can be unsubscribed when the tier or country changes. */
    var topics: Set<String>
        get() = p.getStringSet("topics", emptySet())?.toSet() ?: emptySet()
        set(v) { p.edit().putStringSet("topics", v).apply() }

    /** Ids already shown/notified, so a push is not repeated. */
    var seenIds: Set<String>
        get() = p.getStringSet("seen", emptySet())?.toSet() ?: emptySet()
        set(v) { p.edit().putStringSet("seen", v.toList().takeLast(300).toSet()).apply() }

    /** Cached inbox items (still locked), shown offline. */
    var items: List<InboxItem>
        get() = readArray("items") { o ->
            InboxItem(o.getString("id"), o.getString("kind"), o.optString("title"), o.optString("cipher"),
                o.optLong("createdAt"), if (o.has("expiresAt")) o.optLong("expiresAt") else null, o.optString("status", "new"))
        }
        set(v) = writeArray("items", v.takeLast(60)) { i ->
            JSONObject().put("id", i.id).put("kind", i.kind).put("title", i.title).put("cipher", i.cipher)
                .put("createdAt", i.createdAt).put("status", i.status).apply { i.expiresAt?.let { put("expiresAt", it) } }
        }

    var broadcasts: List<CloudLogic.Broadcast>
        get() = readArray("broadcasts") { o ->
            CloudLogic.Broadcast(o.getString("id"), o.optString("title"), o.optString("body"), o.optString("audience", "ALL"),
                o.optString("country"), o.optLong("createdAt"), if (o.has("expiresAt")) o.optLong("expiresAt") else null)
        }
        set(v) = writeArray("broadcasts", v.takeLast(40)) { b ->
            JSONObject().put("id", b.id).put("title", b.title).put("body", b.body).put("audience", b.audience)
                .put("country", b.country).put("createdAt", b.createdAt).apply { b.expiresAt?.let { put("expiresAt", it) } }
        }

    var appConfig: CloudLogic.AppConfig?
        get() = p.getString("appconfig", null)?.let { s ->
            try {
                val o = JSONObject(s)
                CloudLogic.AppConfig(o.optInt("latestVersionCode"), o.optString("latestVersionName"), o.optInt("minVersionCode"),
                    o.optString("apkUrl"), o.optString("notes"), o.optInt("contentVersion"), o.optString("contentUrl"))
            } catch (e: Exception) { null }
        }
        set(v) {
            val e = p.edit()
            if (v == null) e.remove("appconfig") else e.putString("appconfig", JSONObject().put("latestVersionCode", v.latestVersionCode)
                .put("latestVersionName", v.latestVersionName).put("minVersionCode", v.minVersionCode).put("apkUrl", v.apkUrl)
                .put("notes", v.notes).put("contentVersion", v.contentVersion).put("contentUrl", v.contentUrl).toString())
            e.apply()
        }

    fun setItemStatus(id: String, status: String) { items = items.map { if (it.id == id) it.copy(status = status) else it } }

    /** Forget everything cloud-related on this phone (the private key stays until [CloudKeys.erase]). */
    fun clearAll() { p.edit().clear().apply() }

    private fun <T> readArray(key: String, f: (JSONObject) -> T): List<T> {
        val s = p.getString(key, null) ?: return emptyList()
        return try { val a = JSONArray(s); (0 until a.length()).mapNotNull { runCatching { f(a.getJSONObject(it)) }.getOrNull() } } catch (e: Exception) { emptyList() }
    }

    private fun <T> writeArray(key: String, v: List<T>, f: (T) -> JSONObject) {
        p.edit().putString(key, JSONArray().also { a -> v.forEach { a.put(f(it)) } }.toString()).apply()
    }
}

/**
 * The phone's ECDH key pair for the inbox. The private key is made here, never leaves the phone, and is stored encrypted
 * by the hardware-backed Android Keystore key (DbKey.seal). Only the public key is ever sent.
 */
object CloudKeys {
    private const val PREFS = "xplore_cloud_keys"

    @Synchronized
    fun keyPair(ctx: Context): KeyPair {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sealed = p.getString("priv", null)
        if (sealed != null) {
            try {
                val priv = CloudCrypto.privateFromPkcs8(DbKey.open(Base64.decode(sealed, Base64.NO_WRAP)))
                val pub = CloudCrypto.publicFromX509(CloudCrypto.unb64(p.getString("pub", "") ?: ""))
                return KeyPair(pub, priv)
            } catch (e: Exception) { /* unreadable: make a new one below */ }
        }
        val kp = CloudCrypto.generateKeyPair()
        p.edit()
            .putString("priv", Base64.encodeToString(DbKey.seal(kp.private.encoded), Base64.NO_WRAP))
            .putString("pub", CloudCrypto.publicKeyB64(kp.public))
            .apply()
        return kp
    }

    /** X.509 base64 of the public key (what goes into devices/{memberId}.publicKey). */
    fun publicKeyB64(ctx: Context): String = CloudCrypto.publicKeyB64(keyPair(ctx).public)

    fun erase(ctx: Context) { ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply() }
}
