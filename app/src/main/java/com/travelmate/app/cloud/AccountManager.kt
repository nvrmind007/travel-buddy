package com.travelmate.app.cloud

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessaging
import com.travelmate.app.data.CloudConfig
import com.travelmate.app.data.CloudKeys
import com.travelmate.app.data.CloudStore
import com.travelmate.app.logic.AccountRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.Date

data class AccountState(val signedIn: Boolean, val uid: String, val email: String, val name: String, val verified: Boolean) {
    companion object { val GUEST = AccountState(false, "", "", "", false) }
}

/**
 * Email + password accounts (Firebase Auth). Passwords go straight to Firebase and are never stored by the app.
 * Starts from the saved state, so for a guest nothing from Firebase is loaded and no network is used.
 * Google sign-in is NOT included yet (it needs the app's signing fingerprint registered in the Firebase console); it can be added later.
 */
class AccountManager private constructor(private val app: Context) {
    val store = CloudStore(app)
    private val _state = MutableStateFlow(read())
    /** Current user state; collect it in the UI. */
    val state: StateFlow<AccountState> = _state

    val available: Boolean get() = CloudConfig.load(app) != null
    /** The owner's setting: true = everyone must create an account (no guest mode). */
    val requireAccount: Boolean get() = CloudConfig.load(app)?.requireAccount == true

    private fun read() = if (store.signedIn) AccountState(true, store.uid, store.email, store.displayName, store.emailVerified) else AccountState.GUEST
    private fun publish() { _state.value = read() }

    private fun fail(e: Exception) = CloudResult(false, AccountRules.friendlyAuthError(e::class.java.simpleName + " " + (e.message ?: "")))
    private val notAvailable = CloudResult(false, "Accounts are not switched on in this version of the app yet.")

    private fun remember(u: FirebaseUser, name: String?) {
        if (store.uid != u.uid) { val keepTerms = store.termsAt to store.privacyAt; store.clearAll(); store.termsAt = keepTerms.first; store.privacyAt = keepTerms.second }
        store.uid = u.uid
        store.email = u.email ?: store.email
        store.displayName = name ?: u.displayName ?: store.displayName
        store.emailVerified = u.isEmailVerified
        store.consent = true
        publish()
    }

    suspend fun signUp(name: String, email: String, password: String, acceptTerms: Boolean, acceptPrivacy: Boolean): CloudResult {
        AccountRules.signUpProblem(name, email, password, acceptTerms, acceptPrivacy)?.let { return CloudResult(false, it) }
        if (!available) return notAvailable
        return try {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                store.termsAt = now; store.privacyAt = now
                val auth = Fb.auth(app)
                val u = auth.createUserWithEmailAndPassword(email.trim(), password).await().user ?: error("unavailable")
                runCatching { u.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await() }
                remember(u, name.trim())
                // the user's own document: always a plain Explorer; only an admin can promote it
                runCatching {
                    Fb.db(app).collection("users").document(u.uid).set(
                        mapOf(
                            "name" to name.trim(), "email" to email.trim(), "tier" to "EXPLORER", "memberUntil" to 0, "revoked" to false,
                            "createdAt" to FieldValue.serverTimestamp(), "lastSeenAt" to FieldValue.serverTimestamp(),
                            "termsAcceptedAt" to Timestamp(Date(now)), "privacyAcceptedAt" to Timestamp(Date(now)),
                        ),
                    ).await()
                }
                runCatching { u.sendEmailVerification().await() }
            }
            CloudSync.schedule(app)
            CloudResult(true, "Account created. We sent a link to ${email.trim()}. Tap it, then come back here.")
        } catch (e: Exception) { fail(e) }
    }

    suspend fun signIn(email: String, password: String): CloudResult {
        AccountRules.signInProblem(email, password)?.let { return CloudResult(false, it) }
        if (!available) return notAvailable
        return try {
            val verified = withContext(Dispatchers.IO) {
                val u = Fb.auth(app).signInWithEmailAndPassword(email.trim(), password).await().user ?: error("unavailable")
                runCatching { u.reload().await() }
                remember(u, null)
                u.isEmailVerified
            }
            CloudSync.schedule(app)
            if (verified) { runCatching { CloudSync.get(app).syncNow() }; CloudResult(true, "Signed in.") }
            else CloudResult(true, "Signed in. Please verify your email: we sent you a link.")
        } catch (e: Exception) { fail(e) }
    }

    suspend fun sendVerification(): CloudResult {
        if (!available || !store.signedIn) return notAvailable
        return try {
            withContext(Dispatchers.IO) { Fb.auth(app).currentUser?.sendEmailVerification()?.await() }
            CloudResult(true, "We sent a new link to ${store.email}. Check your inbox and spam folder.")
        } catch (e: Exception) { fail(e) }
    }

    /** Re-reads the account from Firebase (after the user tapped the email link). Starts the first sync when verified. */
    suspend fun refresh(): CloudResult {
        if (!available || !store.signedIn) return CloudResult(false, "You are not signed in.")
        return try {
            val v = withContext(Dispatchers.IO) {
                val u = Fb.auth(app).currentUser
                if (u == null) { store.clearAll(); publish(); return@withContext null }
                u.reload().await(); remember(u, null); u.isEmailVerified
            }
            when (v) {
                null -> CloudResult(false, "You were signed out. Please sign in again.")
                true -> { runCatching { CloudSync.get(app).syncNow() }; CloudResult(true, "Email verified. You are all set.") }
                false -> CloudResult(false, "Your email is not verified yet. Tap the link we sent, then try again.")
            }
        } catch (e: Exception) { fail(e) }
    }

    suspend fun resetPassword(email: String): CloudResult {
        AccountRules.emailProblem(email)?.let { return CloudResult(false, it) }
        if (!available) return notAvailable
        return try {
            withContext(Dispatchers.IO) { Fb.auth(app).sendPasswordResetEmail(email.trim()).await() }
            CloudResult(true, "If there is an account for ${email.trim()}, we sent a link to choose a new password.")
        } catch (e: Exception) {
            // never reveal whether an address has an account
            if (AccountRules.friendlyAuthError(e::class.java.simpleName + " " + e.message).startsWith("There is no account"))
                CloudResult(true, "If there is an account for ${email.trim()}, we sent a link to choose a new password.") else fail(e)
        }
    }

    /** Stops push, forgets everything cloud-related on this phone (trips already added stay). Works offline. */
    suspend fun signOut() {
        val topics = store.topics
        if (available && store.signedIn) runCatching {
            withContext(Dispatchers.IO) {
                val m = FirebaseMessaging.getInstance()
                topics.forEach { runCatching { m.unsubscribeFromTopic(it).await() } }
                runCatching { m.deleteToken().await() }
                m.isAutoInitEnabled = false
                Fb.auth(app).signOut()
            }
        }
        CloudSync.cancel(app)
        store.clearAll(); CloudKeys.erase(app); publish()
    }

    /** Deletes users/{uid}, devices/{uid} and the sign-in itself. Needs the password again, for safety. */
    suspend fun deleteAccount(password: String): CloudResult {
        if (!store.signedIn) return CloudResult(false, "You are not signed in.")
        if (!available) return notAvailable
        if (password.isEmpty()) return CloudResult(false, "Please enter your password to confirm.")
        return try {
            withContext(Dispatchers.IO) {
                val auth = Fb.auth(app)
                val u = auth.currentUser ?: error("unavailable")
                u.reauthenticate(EmailAuthProvider.getCredential(u.email ?: store.email, password)).await()
                val db = Fb.db(app)
                db.collection("devices").document(u.uid).delete().await()
                db.collection("users").document(u.uid).delete().await()
                u.delete().await()
            }
            signOut()
            CloudResult(true, "Your account and cloud data were deleted.")
        } catch (e: Exception) { fail(e) }
    }

    companion object {
        @Volatile private var inst: AccountManager? = null
        fun get(ctx: Context): AccountManager = inst ?: synchronized(this) { inst ?: AccountManager(ctx.applicationContext).also { inst = it } }
    }
}
