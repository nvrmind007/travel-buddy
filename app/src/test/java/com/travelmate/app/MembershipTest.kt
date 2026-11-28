package com.travelmate.app

import com.travelmate.app.data.CodeStorage
import com.travelmate.app.data.EntitlementStore
import com.travelmate.app.logic.Entitlement
import com.travelmate.app.logic.Feature
import com.travelmate.app.logic.Membership
import com.travelmate.app.logic.Tier
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class MembershipTest {
    private fun keys(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun pubB64(k: KeyPair) = Base64.getEncoder().encodeToString(k.public.encoded)
    private val u = Base64.getUrlEncoder().withoutPadding()

    private fun sign(k: KeyPair, json: String): String {
        val bytes = json.toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(bytes); sign() }
        return "XB1-" + u.encodeToString(bytes) + "." + u.encodeToString(sig)
    }

    private fun payload(exp: Long = 0, tier: String = "MEMBER", name: String = "Asha Rao") =
        """{"v":1,"id":"abc123","name":"$name","tier":"$tier","exp":$exp,"iss":20000}"""

    @Test fun roundTripValid() {
        val k = keys()
        val r = Entitlement.verify(sign(k, payload(exp = 20100)), 20050, pubB64(k))
        assertTrue(r is Entitlement.Result.Valid)
        val p = (r as Entitlement.Result.Valid).payload
        assertEquals("Asha Rao", p.name); assertEquals(Tier.MEMBER, p.tier); assertEquals(20100L, p.exp); assertEquals("abc123", p.id)
    }

    @Test fun neverExpires() {
        val k = keys()
        val r = Entitlement.verify(sign(k, payload(exp = 0)), 99999, pubB64(k))
        assertTrue(r is Entitlement.Result.Valid && r.payload.neverExpires)
    }

    @Test fun lastDayStillValidThenExpired() {
        val k = keys(); val c = sign(k, payload(exp = 20100))
        assertTrue(Entitlement.verify(c, 20100, pubB64(k)) is Entitlement.Result.Valid)
        assertEquals(Entitlement.Result.Expired, Entitlement.verify(c, 20101, pubB64(k)))
    }

    @Test fun whitespaceAroundCodeIsFine() {
        val k = keys()
        val c = sign(k, payload())
        assertTrue(Entitlement.verify("  " + c.substring(0, 20) + "\n" + c.substring(20) + " ", 1, pubB64(k)) is Entitlement.Result.Valid)
    }

    @Test fun tamperedPayloadFails() {
        val k = keys(); val c = sign(k, payload(exp = 20100))
        val sigPart = c.substringAfter('.')
        val forged = "XB1-" + u.encodeToString(payload(exp = 0).toByteArray()) + "." + sigPart
        assertEquals(Entitlement.Result.BadSignature, Entitlement.verify(forged, 1, pubB64(k)))
    }

    @Test fun tamperedSignatureFails() {
        val k = keys(); val c = sign(k, payload())
        val flipped = c.dropLast(3) + (if (c.endsWith("AAA")) "BBB" else "AAA")
        val r = Entitlement.verify(flipped, 1, pubB64(k))
        assertTrue(r is Entitlement.Result.BadSignature || r is Entitlement.Result.Malformed)
    }

    @Test fun wrongKeyFails() {
        val a = keys(); val b = keys()
        assertEquals(Entitlement.Result.BadSignature, Entitlement.verify(sign(a, payload()), 1, pubB64(b)))
    }

    @Test fun productionKeyRejectsTestSignedCode() {
        val k = keys()
        assertEquals(Entitlement.Result.BadSignature, Entitlement.verify(sign(k, payload())  , 1))
    }

    @Test fun wrongTier() {
        val k = keys()
        assertEquals(Entitlement.Result.WrongTier, Entitlement.verify(sign(k, payload(tier = "EXPLORER")), 1, pubB64(k)))
    }

    @Test fun malformedNeverThrows() {
        val k = keys(); val pk = pubB64(k)
        for (bad in listOf("", "   ", "hello", "XB1-", "XB1-.", "XB1-abc", "XB1-abc.def", "XB1-!!!.???", "XB1-a.b.c", "xb1-abc.def", "A".repeat(5000))) {
            assertTrue("'$bad'", Entitlement.verify(bad, 1, pk) is Entitlement.Result.Malformed || Entitlement.verify(bad, 1, pk) is Entitlement.Result.BadSignature)
        }
        assertEquals(Entitlement.Result.Malformed, Entitlement.verify("nonsense", 1, "not a key"))
    }

    @Test fun signedButBrokenPayloadIsMalformed() {
        val k = keys()
        assertEquals(Entitlement.Result.Malformed, Entitlement.verify(sign(k, "not json"), 1, pubB64(k)))
        assertEquals(Entitlement.Result.Malformed, Entitlement.verify(sign(k, """{"v":2,"id":"x","name":"n","tier":"MEMBER","exp":0,"iss":1}"""), 1, pubB64(k)))
        assertEquals(Entitlement.Result.Malformed, Entitlement.verify(sign(k, """{"v":1,"name":"n","tier":"MEMBER","exp":0,"iss":1}"""), 1, pubB64(k)))
    }

    @Test fun nameWithEscapesAndUnicode() {
        val k = keys()
        val r = Entitlement.verify(sign(k, payload(name = "Zo\\u00eb \\\"Z\\\" Rao")), 1, pubB64(k))
        assertEquals("Zoë \"Z\" Rao", (r as Entitlement.Result.Valid).payload.name)
    }

    // ---- the real tool-issued demo code, checked against the embedded production public key ----
    @Test fun realDemoCodeVerifiesWithProductionKey() {
        val code = "XB1-eyJ2IjoxLCJpZCI6InBmbUdFUGE0MHZNIiwibmFtZSI6IkRlbW8gTWVtYmVyIiwidGllciI6Ik1FTUJFUiIsImV4cCI6MjA4MTUsImlzcyI6MjA3ODV9." +
            "MEYCIQC8LEGf8vy3Io09PQYSMx6CspSKeyCQDcmfKaO2QHZJ1wIhANPSsw7rB-sD3yEODlz3JUDX7Ez10XM_5hRbcVGE4q1z"
        val r = Entitlement.verify(code, 20790)
        assertTrue(r is Entitlement.Result.Valid)
        assertEquals("Demo Member", (r as Entitlement.Result.Valid).payload.name)
        assertEquals(Entitlement.Result.Expired, Entitlement.verify(code, 20816))
    }

    // ---- store ----
    private class Mem(var v: String? = null) : CodeStorage {
        override fun read() = v
        override fun write(code: String) { v = code }
        override fun erase() { v = null }
    }

    @Test fun storeActivateAndReverify() {
        val k = keys(); val mem = Mem(); val s = EntitlementStore(mem, pubB64(k))
        assertEquals(Tier.EXPLORER, s.tier(100)); assertNull(s.memberName(100))
        assertTrue(s.activate(sign(k, payload(exp = 200)), 100) is Entitlement.Result.Valid)
        assertEquals(Tier.MEMBER, s.tier(100)); assertEquals("Asha Rao", s.memberName(100)); assertEquals(200L, s.expiryDay(100))
        assertEquals(Tier.EXPLORER, s.tier(201))   // expired later
        s.clear(); assertEquals(Tier.EXPLORER, s.tier(100))
    }

    @Test fun storeRejectsBadCodeAndKeepsNothing() {
        val a = keys(); val b = keys(); val mem = Mem(); val s = EntitlementStore(mem, pubB64(b))
        assertEquals(Entitlement.Result.BadSignature, s.activate(sign(a, payload()), 1))
        assertNull(mem.v); assertEquals(Tier.EXPLORER, s.tier(1))
    }

    @Test fun editingStoredTextCannotUnlock() {
        val k = keys(); val mem = Mem(); val s = EntitlementStore(mem, pubB64(k))
        s.activate(sign(k, payload(exp = 200)), 100)
        val code = mem.v!!
        mem.v = "XB1-" + u.encodeToString(payload(exp = 0).toByteArray()) + "." + code.substringAfter('.')
        assertEquals(Tier.EXPLORER, s.tier(100))
        mem.v = "MEMBER"; assertEquals(Tier.EXPLORER, s.tier(100))
    }

    @Test fun forcedTierForTestsOnly() {
        assertEquals(Tier.MEMBER, EntitlementStore(Mem(), forcedTier = Tier.MEMBER).tier(1))
        assertEquals(Tier.EXPLORER, EntitlementStore(Mem()).tier(1))
    }

    // ---- tier table ----
    @Test fun safetyFeaturesAreAlwaysFree() {
        for (f in listOf(Feature.SOS, Feature.EMERGENCY_NUMBERS, Feature.TAKE_ME_BACK)) {
            assertFalse("$f must never be member only", f.memberOnly)
            assertTrue(Membership.allows(f, Tier.EXPLORER))
        }
    }

    @Test fun tableSplitAndAllows() {
        assertTrue(Membership.allows(Feature.HOME, Tier.EXPLORER))
        assertFalse(Membership.allows(Feature.SPEAK, Tier.EXPLORER))
        assertTrue(Membership.allows(Feature.SPEAK, Tier.MEMBER))
        for (f in Feature.values()) assertTrue(Membership.allows(f, Tier.MEMBER))
        assertTrue(Membership.freeFeatures.isNotEmpty() && Membership.memberFeatures.isNotEmpty())
        assertEquals(Feature.values().size, Membership.freeFeatures.size + Membership.memberFeatures.size)
    }

    @Test fun everyFeatureHasAMessage() {
        for (f in Feature.values()) assertTrue(Membership.lockedMessage(f).isNotBlank())
    }

    @Test fun limits() {
        assertEquals(5, Membership.limit(Feature.DOCUMENTS))
        assertNull(Membership.limit(Feature.HOME))
        assertEquals(5, Membership.limit(Feature.DOCUMENTS, Tier.EXPLORER))
        assertNull(Membership.limit(Feature.DOCUMENTS, Tier.MEMBER))
        assertFalse(Membership.atLimit(Feature.DOCUMENTS, Tier.EXPLORER, 4))
        assertTrue(Membership.atLimit(Feature.DOCUMENTS, Tier.EXPLORER, 5))
        assertFalse(Membership.atLimit(Feature.DOCUMENTS, Tier.MEMBER, 500))
    }
}
