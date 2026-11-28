package com.travelmate.app

import com.travelmate.app.data.CloudConfig
import com.travelmate.app.data.CodeStorage
import com.travelmate.app.data.EntitlementStore
import com.travelmate.app.logic.AccountRules
import com.travelmate.app.logic.CloudMembership
import com.travelmate.app.logic.CloudUser
import com.travelmate.app.logic.CloudCrypto
import com.travelmate.app.logic.CloudLogic
import com.travelmate.app.logic.CloudLogic.Broadcast
import com.travelmate.app.logic.Entitlement
import com.travelmate.app.logic.Tier
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class CloudTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun toHex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    // ---- HKDF: RFC 5869 test case 1 ----
    @Test fun hkdfRfc5869Case1() {
        val okm = CloudCrypto.hkdf(hex("0b".repeat(22)), hex("000102030405060708090a0b0c"), hex("f0f1f2f3f4f5f6f7f8f9"), 42)
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", toHex(okm))
    }

    // RFC 5869 test case 3 (empty salt and info) proves the empty-salt path used by the inbox
    @Test fun hkdfRfc5869Case3EmptySalt() {
        val okm = CloudCrypto.hkdf(hex("0b".repeat(22)), ByteArray(0), ByteArray(0), 42)
        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8", toHex(okm))
    }

    // ---- ECIES ----
    @Test fun roundTrip() {
        val me = CloudCrypto.generateKeyPair()
        val text = "XPT1.hello trip é中"
        val c = CloudCrypto.encrypt(text.toByteArray(), me.public.encoded)
        assertEquals(3, c.split('.').size)
        assertEquals(text, CloudCrypto.decryptToString(c, me.private))
    }

    @Test fun twoEncryptionsDiffer() {
        val me = CloudCrypto.generateKeyPair()
        assertNotEquals(CloudCrypto.encrypt(byteArrayOf(1), me.public.encoded), CloudCrypto.encrypt(byteArrayOf(1), me.public.encoded))
    }

    @Test fun wrongKeyFails() {
        val a = CloudCrypto.generateKeyPair(); val b = CloudCrypto.generateKeyPair()
        assertNull(CloudCrypto.decrypt(CloudCrypto.encrypt("secret".toByteArray(), a.public.encoded), b.private))
    }

    @Test fun tamperDetected() {
        val me = CloudCrypto.generateKeyPair()
        val parts = CloudCrypto.encrypt("secret trip".toByteArray(), me.public.encoded).split('.')
        val ct = CloudCrypto.unb64url(parts[2]); ct[0] = (ct[0].toInt() xor 1).toByte()
        assertNull(CloudCrypto.decrypt(parts[0] + "." + parts[1] + "." + CloudCrypto.b64url(ct), me.private))
        val iv = CloudCrypto.unb64url(parts[1]); iv[0] = (iv[0].toInt() xor 1).toByte()
        assertNull(CloudCrypto.decrypt(parts[0] + "." + CloudCrypto.b64url(iv) + "." + parts[2], me.private))
    }

    @Test fun garbageNeverThrows() {
        val me = CloudCrypto.generateKeyPair()
        for (s in listOf("", "a.b", "a.b.c", "....", "!!!.!!!.!!!", "x".repeat(3000))) assertNull(CloudCrypto.decrypt(s, me.private))
    }

    @Test fun publicKeyIsX509P256() {
        val kp = CloudCrypto.generateKeyPair()
        val b = CloudCrypto.unb64(CloudCrypto.publicKeyB64(kp.public))
        assertEquals(91, b.size)                         // X.509 DER of an uncompressed P-256 key
        assertEquals(kp.public, CloudCrypto.publicFromX509(b))
    }

    // ---- vectors file for iPhone and JS ----
    @Test fun vectorsFileMatchesImplementation() {
        val file = File("../docs/ios/cloud-vectors.json")
        if (!file.exists()) {                         // one-off generation; committed afterwards
            file.parentFile.mkdirs()
            val recipient = CloudCrypto.generateKeyPair(); val eph = CloudCrypto.generateKeyPair()
            val iv = ByteArray(12) { (it * 7 + 3).toByte() }
            val plain = "XPT1.example-trip-package-text ✈ Lisbon"
            val cipher = CloudCrypto.encrypt(plain.toByteArray(), recipient.public.encoded, eph, iv)
            val o = JSONObject()
                .put("description", "XPLORE inbox ECIES vector. ECDH P-256, Z = shared X (32 bytes), key = HKDF-SHA256(ikm=Z, salt=empty, info='xplore-inbox-v1', 32), AES-256-GCM, 12-byte IV, no AAD. cipher = b64url(ephemeralPublicX509) . b64url(iv) . b64url(ciphertext||tag)")
                .put("info", CloudCrypto.INFO)
                .put("recipientPrivatePkcs8B64", CloudCrypto.privateKeyB64(recipient.private))
                .put("recipientPublicX509B64", CloudCrypto.publicKeyB64(recipient.public))
                .put("ephemeralPrivatePkcs8B64", CloudCrypto.privateKeyB64(eph.private))
                .put("ephemeralPublicX509B64", CloudCrypto.publicKeyB64(eph.public))
                .put("ivHex", toHex(iv))
                .put("plaintextUtf8", plain)
                .put("cipher", cipher)
            file.writeText(o.toString(2) + "\n")
        }
        val o = JSONObject(file.readText())
        val recipientPriv = CloudCrypto.privateFromPkcs8(CloudCrypto.unb64(o.getString("recipientPrivatePkcs8B64")))
        assertEquals(o.getString("plaintextUtf8"), CloudCrypto.decryptToString(o.getString("cipher"), recipientPriv))
        // deterministic re-encryption with the fixed ephemeral key and IV reproduces the exact cipher
        val eph = KeyPair(CloudCrypto.publicFromX509(CloudCrypto.unb64(o.getString("ephemeralPublicX509B64"))),
            CloudCrypto.privateFromPkcs8(CloudCrypto.unb64(o.getString("ephemeralPrivatePkcs8B64"))))
        assertEquals(o.getString("cipher"), CloudCrypto.encrypt(o.getString("plaintextUtf8").toByteArray(),
            CloudCrypto.unb64(o.getString("recipientPublicX509B64")), eph, hex(o.getString("ivHex"))))
    }

    // ---- broadcasts ----
    private fun b(id: String, aud: String = "ALL", country: String = "", exp: Long? = null, created: Long = 1) = Broadcast(id, "t$id", "b", aud, country, created, exp)

    @Test fun broadcastAudience() {
        val all = listOf(b("a"), b("m", "MEMBERS"), b("e", "EXPLORERS"), b("x", "NOPE"))
        assertEquals(listOf("a", "m"), CloudLogic.visibleBroadcasts(all, true, "IN", 10).map { it.id })
        assertEquals(listOf("a", "e"), CloudLogic.visibleBroadcasts(all, false, "IN", 10).map { it.id })
    }

    @Test fun broadcastCountryAndExpiryAndOrder() {
        val all = listOf(b("in", country = "in", created = 1), b("fr", country = "FR"), b("old", exp = 5), b("live", exp = 50, created = 9), b("zero", exp = 0, created = 3))
        assertEquals(listOf("live", "zero", "in"), CloudLogic.visibleBroadcasts(all, false, "IN", 10).map { it.id })
    }

    @Test fun updateLogic() {
        val cfg = CloudLogic.AppConfig(latestVersionCode = 30, minVersionCode = 25)
        assertTrue(CloudLogic.updateAvailable(23, cfg)); assertFalse(CloudLogic.updateAvailable(30, cfg)); assertFalse(CloudLogic.updateAvailable(23, null))
        assertTrue(CloudLogic.updateRequired(23, cfg)); assertFalse(CloudLogic.updateRequired(25, cfg)); assertFalse(CloudLogic.updateRequired(1, null))
    }

    @Test fun onlyHttpsLinksOpen() {
        assertEquals("https://x.org/a.apk", CloudLogic.safeUrl(" https://x.org/a.apk "))
        assertNull(CloudLogic.safeUrl("http://x.org")); assertNull(CloudLogic.safeUrl("javascript:alert(1)")); assertNull(CloudLogic.safeUrl("https://a b"))
    }

    @Test fun topics() {
        assertEquals(setOf("all", "members", "country-in"), CloudLogic.topics(true, "IN"))
        assertEquals(setOf("all", "explorers"), CloudLogic.topics(false, ""))
        assertEquals(setOf("all", "explorers"), CloudLogic.topics(false, "../"))
    }

    // ---- leads ----
    @Test fun leadValidation() {
        assertNull(CloudLogic.validateLead("Asha Rao", "+91 98765 43210", "Bali", "hi", true))
        assertNotNull(CloudLogic.validateLead("Asha Rao", "+91 98765 43210", "Bali", "hi", false))
        assertNotNull(CloudLogic.validateLead("", "+91 98765 43210", "Bali", "", true))
        assertNotNull(CloudLogic.validateLead("Asha", "12", "Bali", "", true))
        assertNotNull(CloudLogic.validateLead("Asha", "call me", "Bali", "", true))
        assertNotNull(CloudLogic.validateLead("Asha", "9876543210", "x".repeat(101), "", true))
        assertNotNull(CloudLogic.validateLead("Asha", "9876543210", "Bali", "x".repeat(1001), true))
    }

    // ---- config ----
    @Test fun configParsing() {
        val good = """{"enabled":true,"projectId":"p","apiKey":"k","appId":"a","senderId":"s","workerUrl":"https://w","emulatorHost":"10.0.2.2"}"""
        val c = CloudConfig.parse(good)!!
        assertEquals("p", c.projectId); assertEquals("10.0.2.2", c.emulatorHost); assertNull(c.authDomain)
        assertNull(CloudConfig.parse(null)); assertNull(CloudConfig.parse("")); assertNull(CloudConfig.parse("not json"))
        assertNull(CloudConfig.parse(good.replace("true", "false")))
        assertNull(CloudConfig.parse("""{"enabled":true,"projectId":"p"}"""))
        assertNull(CloudConfig.parse("""{"projectId":"p","apiKey":"k","appId":"a","senderId":"s"}"""))   // enabled missing = off
        assertNull(CloudConfig.parse(good.replace("\"emulatorHost\":\"10.0.2.2\"", "\"emulatorHost\":\"\""))!!.emulatorHost)
    }

    // ---- revocation ----
    private class Mem(var v: String? = null, val revoked: MutableSet<String> = mutableSetOf()) : CodeStorage {
        override fun read() = v
        override fun write(code: String) { v = code }
        override fun erase() { v = null }
        override fun readRevoked(): Set<String> = revoked
        override fun addRevoked(id: String) { revoked += id }
    }

    private fun keys(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun code(k: KeyPair, id: String): String {
        val u = Base64.getUrlEncoder().withoutPadding()
        val bytes = """{"v":1,"id":"$id","name":"Asha","tier":"MEMBER","exp":0,"iss":1}""".toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(bytes); sign() }
        return "XB1-" + u.encodeToString(bytes) + "." + u.encodeToString(sig)
    }

    @Test fun revocationDowngradesAndBlocksReuse() {
        val k = keys(); val mem = Mem(); val pub = Base64.getEncoder().encodeToString(k.public.encoded)
        val s = EntitlementStore(mem, pub)
        val c = code(k, "m1")
        assertTrue(s.activate(c, 5) is Entitlement.Result.Valid)
        assertEquals("m1", s.savedMemberId(5)); assertEquals(c, s.savedCode())
        s.markRevoked("other"); assertEquals(Tier.MEMBER, s.tier(5))        // somebody else's id changes nothing
        s.markRevoked("m1")
        assertEquals(Tier.EXPLORER, s.tier(5)); assertNull(s.current(5))
        assertEquals(Entitlement.Result.Revoked, s.activate(c, 5))            // the same code cannot be typed in again
        assertTrue(s.activate(code(k, "m2"), 5) is Entitlement.Result.Valid)  // a new member id still works
        assertEquals(Tier.MEMBER, s.tier(5))
    }

    // ---- account rules ----
    @Test fun emailRules() {
        for (ok in listOf("a@b.co", "asha.rao+trip@example.com", " me@mail.example.org ")) assertTrue(ok, AccountRules.validEmail(ok))
        for (bad in listOf("", "a", "a@b", "a@@b.com", "a b@c.com", "@b.com", "a@b.c", "a@.com")) assertFalse(bad, AccountRules.validEmail(bad))
    }

    @Test fun signUpRules() {
        assertNull(AccountRules.signUpProblem("Asha", "a@b.com", "12345678", true, true))
        assertNotNull(AccountRules.signUpProblem("A", "a@b.com", "12345678", true, true))              // name too short
        assertNotNull(AccountRules.signUpProblem("x".repeat(81), "a@b.com", "12345678", true, true))   // name too long
        assertNull(AccountRules.signUpProblem("x".repeat(80), "a@b.com", "12345678", true, true))
        assertNotNull(AccountRules.signUpProblem("Asha", "nope", "12345678", true, true))
        assertNotNull(AccountRules.signUpProblem("Asha", "a@b.com", "1234567", true, true))            // password min 8
        assertTrue(AccountRules.signUpProblem("Asha", "a@b.com", "12345678", false, true)!!.contains("Terms"))
        assertTrue(AccountRules.signUpProblem("Asha", "a@b.com", "12345678", true, false)!!.contains("Privacy"))
        assertNotNull(AccountRules.signInProblem("a@b.com", "")); assertNull(AccountRules.signInProblem("a@b.com", "x"))
    }

    @Test fun authErrorsArePlainEnglish() {
        assertTrue(AccountRules.friendlyAuthError("FirebaseAuthUserCollisionException The email address is already in use by another account").contains("already an account"))
        assertTrue(AccountRules.friendlyAuthError("FirebaseAuthWeakPasswordException").contains("easy to guess"))
        assertTrue(AccountRules.friendlyAuthError("FirebaseAuthInvalidCredentialsException The supplied auth credential is incorrect").contains("do not match"))
        assertTrue(AccountRules.friendlyAuthError("FirebaseNetworkException A network error").contains("No internet"))
        assertTrue(AccountRules.friendlyAuthError("FirebaseTooManyRequestsException").contains("Too many"))
        assertTrue(AccountRules.friendlyAuthError("FirebaseAuthInvalidUserException no user record").contains("no account"))
        assertTrue(AccountRules.friendlyAuthError("Something odd").isNotBlank())
    }

    // ---- cloud membership (users/{uid}) ----
    private fun cu(tier: String = "MEMBER", until: Long = 100, revoked: Boolean = false, synced: Long = 50) = CloudUser("u", "Asha", tier, until, revoked, synced)

    @Test fun cloudMembershipRules() {
        assertTrue(CloudMembership.active(cu(), 100))
        assertFalse(CloudMembership.active(null, 10)); assertFalse(CloudMembership.active(cu(tier = "EXPLORER"), 10))
        assertFalse(CloudMembership.active(cu(until = 0), 10))                  // 0 = none
        assertFalse(CloudMembership.active(cu(revoked = true), 10))
        // past memberUntil: grace of 7 days only when the phone never synced after the end date (offline)
        assertTrue(CloudMembership.active(cu(synced = 90), 107)); assertFalse(CloudMembership.active(cu(synced = 90), 108))
        assertFalse(CloudMembership.active(cu(synced = 101), 101))              // synced after expiry and still expired: no grace
    }

    @Test fun memberUntilZeroAndNeverExpires() {
        assertFalse(CloudMembership.active(cu(until = 0), 1))                       // 0 = not a member
        assertTrue(CloudMembership.active(cu(until = 99999, synced = 50000), 60000)) // 99999 = never expires
        assertTrue(CloudMembership.active(cu(until = 99999, synced = 1), 99998))
        assertFalse(CloudMembership.active(cu(tier = "EXPLORER", until = 99999), 1)) // tier must still be MEMBER
        assertFalse(CloudMembership.active(cu(until = 99999, revoked = true), 1))
        val s = EntitlementStore(Mem(), "", null) { cu(until = 99999) }
        assertEquals(0L, s.expiryDay(20000))                                         // shown as "never"
    }

    @Test fun tierCombinesOfflineCodeAndCloud() {
        val k = keys(); val pub = Base64.getEncoder().encodeToString(k.public.encoded)
        var cloud: CloudUser? = null
        val s = EntitlementStore(Mem(), pub, null) { cloud }
        assertEquals(Tier.EXPLORER, s.tier(10))
        cloud = cu(until = 100); assertEquals(Tier.MEMBER, s.tier(10)); assertEquals("Asha", s.memberName(10)); assertEquals(100L, s.expiryDay(10))
        cloud = cu(until = 100, revoked = true); assertEquals(Tier.EXPLORER, s.tier(10))          // revoked at the next sync
        assertEquals(Tier.EXPLORER, s.tier(500))
        // an offline code still works with no cloud, and a bad one never does
        s.activate(code(k, "m9"), 10); assertEquals(Tier.MEMBER, s.tier(10))
        cloud = null; assertEquals(Tier.MEMBER, s.tier(10))
        val bad = Mem("XB1-bogus.bogus"); assertEquals(Tier.EXPLORER, EntitlementStore(bad, pub, null) { null }.tier(10))
    }

    @Test fun configRequireAccount() {
        val base = """{"enabled":true,"projectId":"p","apiKey":"k","appId":"a","senderId":"s"%s}"""
        assertFalse(CloudConfig.parse(base.format(""))!!.requireAccount)
        assertTrue(CloudConfig.parse(base.format(""","requireAccount":true"""))!!.requireAccount)
    }

    @Test fun revocationDoesNotWeakenSignatureChecks() {
        val k = keys(); val other = keys(); val mem = Mem(); val s = EntitlementStore(mem, Base64.getEncoder().encodeToString(k.public.encoded))
        assertEquals(Entitlement.Result.BadSignature, s.activate(code(other, "m3"), 5))
        s.markRevoked(""); assertTrue(mem.revoked.isEmpty())
    }
}
