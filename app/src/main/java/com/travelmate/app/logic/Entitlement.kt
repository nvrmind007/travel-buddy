package com.travelmate.app.logic

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Offline check of XPLORE activation codes. No server, no account.
 * Code = "XB1-" + base64url(payloadJson) + "." + base64url(ECDSA P-256 signature over the payload bytes).
 * Only the PUBLIC key is in the app, so the app can check codes but never make them.
 */
object Entitlement {
    /** XPLORE's public key (X.509, base64). Made with tools/XploreCodeTool.java keygen. Safe to publish. */
    const val PUBLIC_KEY_B64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE/mBaou7ZbA5Y4zKaXKzMLU0Kl+V4xIzIo0E9hbtjotjYNrPCwGxPQ+WRjgJL++KeyPrciT691m/gnIy07TeREQ=="

    const val PREFIX = "XB1-"
    private const val MAX_CODE_CHARS = 2000

    data class Payload(val id: String, val name: String, val tier: Tier, /** epoch day, 0 = never */ val exp: Long, val iss: Long) {
        val neverExpires: Boolean get() = exp == 0L
    }

    sealed class Result(val message: String) {
        data class Valid(val payload: Payload) : Result("Activated. Welcome, ${payload.name}.")
        object Expired : Result("This code has expired. Please ask XPLORE for a new one.")
        object BadSignature : Result("This code is not genuine. Please check it and try again, or ask XPLORE.")
        object Malformed : Result("That does not look like an XPLORE code. Please paste the whole code.")
        object Revoked : Result("This membership has been switched off by XPLORE. Please contact XPLORE.")
        object WrongTier : Result("This code is not for membership. Please ask XPLORE.")
    }

    /** Never throws. [publicKeyB64] is a parameter so tests can use a throw-away key. */
    fun verify(code: String, todayEpochDay: Long, publicKeyB64: String = PUBLIC_KEY_B64): Result = try {
        check(code, todayEpochDay, publicKeyB64)
    } catch (e: Exception) {
        Result.Malformed
    }

    private fun check(raw: String, today: Long, publicKeyB64: String): Result {
        val code = raw.filterNot { it.isWhitespace() }
        if (code.length > MAX_CODE_CHARS || !code.startsWith(PREFIX)) return Result.Malformed
        val parts = code.substring(PREFIX.length).split('.')
        if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return Result.Malformed
        val payloadBytes = Base64.getUrlDecoder().decode(parts[0])
        val sig = Base64.getUrlDecoder().decode(parts[1])

        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)))
        val ok = try {
            Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(payloadBytes); verify(sig) }
        } catch (e: java.security.SignatureException) { false }
        if (!ok) return Result.BadSignature

        // Signature is good, so the payload was made by XPLORE. Now read it.
        val j = MiniJson.parseFlat(String(payloadBytes, Charsets.UTF_8)) ?: return Result.Malformed
        if (j["v"] != "1") return Result.Malformed
        val id = j["id"] ?: return Result.Malformed
        val name = j["name"] ?: return Result.Malformed
        val tierText = j["tier"] ?: return Result.Malformed
        val exp = j["exp"]?.toLongOrNull() ?: return Result.Malformed
        val iss = j["iss"]?.toLongOrNull() ?: return Result.Malformed
        if (tierText != Tier.MEMBER.name) return Result.WrongTier
        if (exp != 0L && today > exp) return Result.Expired
        return Result.Valid(Payload(id, name, Tier.MEMBER, exp, iss))
    }
}

/** Reads a flat JSON object of strings and whole numbers, enough for activation payloads. Returns null if it is not that. */
internal object MiniJson {
    fun parseFlat(s: String): Map<String, String>? {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun str(): String? {
            if (i >= s.length || s[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) return null
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'u' -> { if (i + 4 > s.length) return null; sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: return null); i += 4 }
                            else -> return null
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }
        ws(); if (i >= s.length || s[i] != '{') return null; i++
        val out = LinkedHashMap<String, String>()
        ws()
        if (i < s.length && s[i] == '}') return out
        while (true) {
            ws(); val k = str() ?: return null
            ws(); if (i >= s.length || s[i] != ':') return null; i++
            ws()
            val v: String = if (i < s.length && s[i] == '"') (str() ?: return null) else {
                val st = i
                while (i < s.length && (s[i].isDigit() || s[i] == '-')) i++
                if (st == i) return null
                s.substring(st, i)
            }
            out[k] = v
            ws()
            if (i >= s.length) return null
            if (s[i] == ',') { i++; continue }
            if (s[i] == '}') return out
            return null
        }
    }
}
