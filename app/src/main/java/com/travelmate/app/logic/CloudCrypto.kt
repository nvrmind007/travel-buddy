package com.travelmate.app.logic

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption for XPLORE Cloud inbox items (ECIES, identical on Android, iPhone and the web dashboard).
 *
 * cipher = base64url(ephemeralPublicKeyX509DER) "." base64url(iv12) "." base64url(ciphertext||tag16)
 * key    = HKDF-SHA256(ikm = ECDH P-256 shared secret X (32 bytes), salt = empty, info = "xplore-inbox-v1", 32 bytes)
 * AES-256-GCM, 12-byte IV, no AAD.
 * Pure JVM code so it can be unit-tested without a phone.
 */
object CloudCrypto {
    const val INFO = "xplore-inbox-v1"
    private val rng = SecureRandom()

    // ---- base64 helpers ----
    fun b64url(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64url(s: String): ByteArray = Base64.getUrlDecoder().decode(s)
    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)

    // ---- HKDF (RFC 5869) with HMAC-SHA256 ----
    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(if (key.isEmpty()) ByteArray(32) else key, "HmacSHA256")); doFinal(data) }

    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..(255 * 32))
        val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        var t = ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        var i = 1
        while (out.size() < length) {
            t = hmac(prk, t + info + byteArrayOf(i.toByte()))
            out.write(t)
            i++
        }
        return out.toByteArray().copyOf(length)
    }

    // ---- keys ----
    fun generateKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), rng) }.generateKeyPair()

    fun publicKeyB64(pub: PublicKey): String = b64(pub.encoded)
    fun privateKeyB64(priv: PrivateKey): String = b64(priv.encoded)
    fun publicFromX509(der: ByteArray): PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
    fun privateFromPkcs8(der: ByteArray): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(der))

    private fun sharedKey(priv: PrivateKey, pub: PublicKey): ByteArray {
        val z = KeyAgreement.getInstance("ECDH").run { init(priv); doPhase(pub, true); generateSecret() }
        return hkdf(z, ByteArray(0), INFO.toByteArray(Charsets.UTF_8), 32)
    }

    // ---- ECIES ----
    /** Encrypts [plain] for [recipientPublicX509]. Ephemeral key and IV are parameters only so tests can fix them. */
    fun encrypt(
        plain: ByteArray,
        recipientPublicX509: ByteArray,
        ephemeral: KeyPair = generateKeyPair(),
        iv: ByteArray = ByteArray(12).also { rng.nextBytes(it) },
    ): String {
        require(iv.size == 12)
        val key = sharedKey(ephemeral.private, publicFromX509(recipientPublicX509))
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
        return b64url(ephemeral.public.encoded) + "." + b64url(iv) + "." + b64url(c.doFinal(plain))
    }

    /** Returns the plain bytes, or null when the cipher is damaged, tampered with, or not for this key. Never throws. */
    fun decrypt(cipher: String, myPrivate: PrivateKey): ByteArray? = try {
        val parts = cipher.trim().split('.')
        if (parts.size != 3) null else {
            val eph = publicFromX509(unb64url(parts[0]))
            val iv = unb64url(parts[1])
            val ct = unb64url(parts[2])
            if (iv.size != 12 || ct.size < 16) null else {
                val key = sharedKey(myPrivate, eph)
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); doFinal(ct)
                }
            }
        }
    } catch (e: Exception) { null }

    fun decryptToString(cipher: String, myPrivate: PrivateKey): String? = decrypt(cipher, myPrivate)?.toString(Charsets.UTF_8)
}
