package com.travelmate.app.logic

/** Pure account rules (no Firebase, no Android) so they can be unit-tested. Every message is plain English. */
object AccountRules {
    private val emailRe = Regex("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$")

    fun validEmail(email: String): Boolean = email.trim().let { it.length <= 254 && emailRe.matches(it) }

    fun emailProblem(email: String): String? = if (validEmail(email)) null else "Please enter a valid email address."

    fun passwordProblem(pw: String): String? = when {
        pw.length < 8 -> "Please choose a password with at least 8 characters."
        pw.length > 128 -> "That password is too long."
        else -> null
    }

    fun nameProblem(name: String): String? = if (name.trim().length in 2..80) null else "Please enter your name (2 to 80 letters)."

    /** Plain-English problem with the sign-up form, or null when it can be sent. */
    fun signUpProblem(name: String, email: String, password: String, acceptTerms: Boolean, acceptPrivacy: Boolean): String? =
        nameProblem(name) ?: emailProblem(email) ?: passwordProblem(password)
            ?: if (!acceptTerms) "Please accept the Terms of Use to create an account."
            else if (!acceptPrivacy) "Please accept the Privacy Policy to create an account."
            else null

    fun signInProblem(email: String, password: String): String? =
        emailProblem(email) ?: if (password.isEmpty()) "Please enter your password." else null

    /**
     * Turns a Firebase error (its class name plus code/message text) into a sentence a traveller understands.
     * Kept as text matching so it is testable without Firebase.
     */
    fun friendlyAuthError(raw: String): String {
        val t = raw.lowercase()
        return when {
            "email_exists" in t || "email-already-in-use" in t || "emailalreadyinuse" in t || "already in use" in t || "collision" in t ->
                "There is already an account with this email. Please sign in instead."
            "weak_password" in t || "weakpassword" in t || "weak-password" in t -> "That password is too easy to guess. Please choose a stronger one."
            "invalid_login" in t || "invalid_password" in t || "wrong-password" in t || "invalidcredentials" in t || "invalid_credential" in t ||
                "supplied auth credential" in t || "password is invalid" in t -> "That email and password do not match. Please try again, or reset your password."
            "user_not_found" in t || "user-not-found" in t || "no user record" in t -> "There is no account with this email. Please create one."
            "user_disabled" in t || "user-disabled" in t || "userdisabled" in t -> "This account has been switched off. Please contact XPLORE."
            "too_many" in t || "too-many" in t || "toomany" in t || "blocked all requests" in t -> "Too many tries. Please wait a few minutes and try again."
            "recent" in t && "login" in t -> "For your safety please sign in again, then try once more."
            "network" in t || "unavailable" in t || "unknownhost" in t || "timeout" in t || "timed out" in t || "unable to resolve" in t ->
                "No internet right now. Please connect and try again."
            "invalid_email" in t || "invalid-email" in t || "badly formatted" in t -> "Please enter a valid email address."
            "unverified" in t -> "Please verify your email first. We sent you a link."
            "permission" in t || "denied" in t -> "XPLORE did not allow that. Please try again later."
            else -> "Something went wrong. Please try again."
        }
    }
}

/** What the cloud last told this phone about the signed-in user (users/{uid}). */
data class CloudUser(
    val uid: String, val name: String, val tier: String, val memberUntil: Long, val revoked: Boolean,
    /** epoch day of the last successful read, used for the offline grace. */
    val syncedDay: Long,
)

/** Is a cloud membership currently active on this phone? Works offline from the cached [CloudUser]. */
object CloudMembership {
    const val GRACE_DAYS = 7L
    /** The dashboard stores 99999 (year 2243) for "no end date". */
    const val NEVER_EXPIRES = 99999L

    /**
     * MEMBER, not revoked, and today is not past memberUntil. If the phone has not been able to sync since memberUntil
     * (it has been offline), a [GRACE_DAYS]-day grace keeps it working. memberUntil 0 means no membership.
     * Revocation is applied when the next sync stores revoked=true.
     */
    fun active(u: CloudUser?, today: Long): Boolean {
        if (u == null || u.revoked || u.tier != "MEMBER" || u.memberUntil <= 0L) return false
        if (u.memberUntil >= NEVER_EXPIRES || today <= u.memberUntil) return true
        val offlineSinceExpiry = u.syncedDay <= u.memberUntil
        return offlineSinceExpiry && today <= u.memberUntil + GRACE_DAYS
    }
}
