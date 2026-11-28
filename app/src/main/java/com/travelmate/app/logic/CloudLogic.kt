package com.travelmate.app.logic

/** Pure rules for XPLORE Cloud (no Firebase, no Android), so they can be unit-tested. */
object CloudLogic {
    data class Broadcast(
        val id: String, val title: String, val body: String,
        val audience: String, val country: String,
        val createdAt: Long, val expiresAt: Long?,
    )

    data class AppConfig(
        val latestVersionCode: Int = 0, val latestVersionName: String = "", val minVersionCode: Int = 0,
        val apkUrl: String = "", val notes: String = "", val contentVersion: Int = 0, val contentUrl: String = "",
    )

    /** Which announcements this phone should show: audience, country and expiry. Newest first. */
    fun visibleBroadcasts(all: List<Broadcast>, isMember: Boolean, countryIso2: String, nowMs: Long): List<Broadcast> =
        all.filter { b ->
            val audienceOk = when (b.audience.uppercase()) {
                "ALL" -> true
                "MEMBERS" -> isMember
                "EXPLORERS" -> !isMember
                else -> false
            }
            val countryOk = b.country.isBlank() || b.country.equals(countryIso2, ignoreCase = true)
            val live = b.expiresAt == null || b.expiresAt <= 0L || b.expiresAt > nowMs
            audienceOk && countryOk && live
        }.sortedByDescending { it.createdAt }

    fun updateAvailable(installed: Int, cfg: AppConfig?): Boolean = cfg != null && cfg.latestVersionCode > installed

    /** True when the installed app is older than the minimum XPLORE still supports. */
    fun updateRequired(installed: Int, cfg: AppConfig?): Boolean = cfg != null && cfg.minVersionCode > installed

    /** Only web links are ever opened from the cloud. */
    fun safeUrl(url: String): String? = url.trim().takeIf { it.startsWith("https://") && it.length < 2000 && it.none(Char::isWhitespace) }

    /** FCM topics this phone should be on. */
    fun topics(isMember: Boolean, countryIso2: String): Set<String> {
        val s = mutableSetOf("all", if (isMember) "members" else "explorers")
        val c = countryIso2.trim().lowercase()
        if (c.length == 2 && c.all { it in 'a'..'z' }) s += "country-$c"
        return s
    }

    /** The expiry of an inbox item: expired items are hidden. */
    fun itemLive(expiresAt: Long?, nowMs: Long): Boolean = expiresAt == null || expiresAt <= 0L || expiresAt > nowMs

    // ---- leads ----
    data class Lead(val name: String, val phone: String, val destination: String, val message: String)

    /** Plain-English problem, or null when the lead is fine to send. */
    fun validateLead(name: String, phone: String, destination: String, message: String, consent: Boolean): String? {
        if (!consent) return "Please tick the box to let XPLORE contact you."
        if (name.trim().length !in 2..100) return "Please enter your name."
        val digits = phone.count { it.isDigit() }
        if (digits < 6 || digits > 15 || phone.length > 30 || phone.any { !(it.isDigit() || it in "+-() .") }) return "Please enter a phone number XPLORE can call or message."
        if (destination.trim().length > 100) return "That destination is too long."
        if (message.length > 1000) return "Your message is too long. Please keep it under 1000 characters."
        return null
    }
}
