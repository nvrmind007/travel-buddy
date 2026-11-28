package com.travelmate.app.data

import android.content.Context
import com.travelmate.app.logic.Entitlement
import com.travelmate.app.logic.Tier

/** Where the activation code text is kept. Small on purpose, so tests can use an in-memory one. */
interface CodeStorage {
    fun read(): String?
    fun write(code: String)
    fun erase()
}

private class PrefsCodeStorage(ctx: Context) : CodeStorage {
    private val p = ctx.applicationContext.getSharedPreferences("xplore_membership", Context.MODE_PRIVATE)
    override fun read(): String? = p.getString("code", null)
    override fun write(code: String) { p.edit().putString("code", code).apply() }
    override fun erase() { p.edit().remove("code").apply() }
}

/**
 * Keeps the activated code and re-checks its signature EVERY time it is read, so editing the stored text cannot unlock anything.
 * [forcedTier] is only for tests (constructor injection). The app itself never sets it.
 */
class EntitlementStore internal constructor(
    private val storage: CodeStorage,
    private val publicKeyB64: String = Entitlement.PUBLIC_KEY_B64,
    private val forcedTier: Tier? = null,
) {
    constructor(ctx: Context) : this(PrefsCodeStorage(ctx))

    /** Checks [code] and, only if it is valid, saves it. Returns the plain-English result. */
    fun activate(code: String, today: Long = todayEpochDay()): Entitlement.Result {
        val r = Entitlement.verify(code, today, publicKeyB64)
        if (r is Entitlement.Result.Valid) storage.write(code.filterNot { it.isWhitespace() })
        return r
    }

    /** The saved code checked again right now, or null when there is none. */
    fun current(today: Long = todayEpochDay()): Entitlement.Result.Valid? {
        val code = storage.read() ?: return null
        return Entitlement.verify(code, today, publicKeyB64) as? Entitlement.Result.Valid
    }

    fun tier(today: Long = todayEpochDay()): Tier = forcedTier ?: if (current(today) != null) Tier.MEMBER else Tier.EXPLORER

    fun memberName(today: Long = todayEpochDay()): String? = current(today)?.payload?.name

    /** Epoch day the membership ends, or 0 for never, or null if not a member. */
    fun expiryDay(today: Long = todayEpochDay()): Long? = current(today)?.payload?.exp

    fun clear() = storage.erase()

    companion object {
        fun todayEpochDay(): Long = java.time.LocalDate.now().toEpochDay()
    }
}
