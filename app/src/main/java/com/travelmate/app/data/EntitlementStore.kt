package com.travelmate.app.data

import android.content.Context
import com.travelmate.app.logic.CloudMembership
import com.travelmate.app.logic.CloudUser
import com.travelmate.app.logic.Entitlement
import com.travelmate.app.logic.Tier

/** Where the activation code text is kept. Small on purpose, so tests can use an in-memory one. */
interface CodeStorage {
    fun read(): String?
    fun write(code: String)
    fun erase()
    /** Member ids XPLORE has revoked (kept so the same code cannot be typed in again). Default: none. */
    fun readRevoked(): Set<String> = emptySet()
    fun addRevoked(id: String) {}
}

private class PrefsCodeStorage(ctx: Context) : CodeStorage {
    private val p = ctx.applicationContext.getSharedPreferences("xplore_membership", Context.MODE_PRIVATE)
    override fun read(): String? = p.getString("code", null)
    override fun write(code: String) { p.edit().putString("code", code).apply() }
    override fun erase() { p.edit().remove("code").apply() }
    override fun readRevoked(): Set<String> = p.getStringSet("revoked", emptySet())?.toSet() ?: emptySet()
    override fun addRevoked(id: String) { p.edit().putStringSet("revoked", readRevoked() + id).apply() }
}

/**
 * Keeps the activated code and re-checks its signature EVERY time it is read, so editing the stored text cannot unlock anything.
 * [forcedTier] is only for tests (constructor injection). The app itself never sets it.
 */
class EntitlementStore internal constructor(
    private val storage: CodeStorage,
    private val publicKeyB64: String = Entitlement.PUBLIC_KEY_B64,
    private val forcedTier: Tier? = null,
    /** What the cloud account last said (users/{uid}); null = none. Added next to, never instead of, the offline code. */
    private val cloudUser: () -> CloudUser? = { null },
) {
    constructor(ctx: Context) : this(PrefsCodeStorage(ctx), cloudUser = { CloudStore(ctx).cloudUser })

    /** Checks [code] and, only if it is valid, saves it. Returns the plain-English result. */
    fun activate(code: String, today: Long = todayEpochDay()): Entitlement.Result {
        val r = Entitlement.verify(code, today, publicKeyB64)
        if (r is Entitlement.Result.Valid && r.payload.id in storage.readRevoked()) return Entitlement.Result.Revoked
        if (r is Entitlement.Result.Valid) storage.write(code.filterNot { it.isWhitespace() })
        return r
    }

    /** The saved code checked again right now, or null when there is none. */
    fun current(today: Long = todayEpochDay()): Entitlement.Result.Valid? {
        val code = storage.read() ?: return null
        val v = Entitlement.verify(code, today, publicKeyB64) as? Entitlement.Result.Valid ?: return null
        return if (v.payload.id in storage.readRevoked()) null else v
    }

    /** XPLORE revoked this member id: the app becomes Explorer and the same code is refused from now on. Signature checks are untouched. */
    fun markRevoked(memberId: String) { if (memberId.isNotBlank()) storage.addRevoked(memberId) }

    /** The member id inside the saved code (even if revoked), for cloud registration and revocation checks. */
    fun savedMemberId(today: Long = todayEpochDay()): String? =
        storage.read()?.let { (Entitlement.verify(it, today, publicKeyB64) as? Entitlement.Result.Valid)?.payload?.id }

    /** The saved code text, or null. */
    fun savedCode(): String? = storage.read()

    /** True when the cached cloud account is an active member (see CloudMembership). */
    fun cloudMember(today: Long = todayEpochDay()): Boolean = CloudMembership.active(cloudUser(), today)

    /** MEMBER when a valid offline code is activated OR the cached cloud account is an active member. */
    fun tier(today: Long = todayEpochDay()): Tier =
        forcedTier ?: if (current(today) != null || cloudMember(today)) Tier.MEMBER else Tier.EXPLORER

    fun memberName(today: Long = todayEpochDay()): String? =
        current(today)?.payload?.name ?: if (cloudMember(today)) cloudUser()?.name else null

    /** Epoch day the membership ends, or 0 for never, or null if not a member. */
    fun expiryDay(today: Long = todayEpochDay()): Long? =
        current(today)?.payload?.exp
            ?: if (cloudMember(today)) cloudUser()?.memberUntil?.let { if (it >= CloudMembership.NEVER_EXPIRES) 0L else it } else null

    fun clear() = storage.erase()

    companion object {
        fun todayEpochDay(): Long = java.time.LocalDate.now().toEpochDay()
    }
}
