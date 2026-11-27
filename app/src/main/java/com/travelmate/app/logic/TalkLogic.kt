package com.travelmate.app.logic

import android.speech.SpeechRecognizer

/** Decides which heard fragments are worth translating while the phone listens continuously. */
object TalkFilter {
    private val fillers = setOf("uh", "um", "umm", "uhh", "hmm", "mm", "mmm", "ah", "oh", "eh", "the", "a", "and", "so")
    private val cjk = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL)

    private fun isCjk(c: Char) = Character.UnicodeScript.of(c.code) in cjk

    /**
     * True when [text] looks like real speech. Drops empty or tiny fragments, filler sounds, and the same sentence heard
     * again within a few seconds (the usual sign of background noise or an echo). Only used for continuous listening:
     * when you press a button to talk, everything is kept.
     */
    fun usable(text: String, previous: String?, sincePreviousMs: Long): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        val chars = t.count { !it.isWhitespace() }
        if (chars < (if (t.any(::isCjk)) 2 else 3)) return false
        if (t.lowercase().trim('.', ',', '!', '?', ' ') in fillers) return false
        if (previous != null && sincePreviousMs in 0..8_000 && previous.trim().equals(t, ignoreCase = true)) return false
        return true
    }
}

/** When continuous listening should stop by itself, to save battery and keep the microphone on no longer than needed. */
object TalkIdle {
    const val SILENCE_MS = 2 * 60_000L
    const val MAX_MS = 15 * 60_000L

    /** A plain sentence saying why listening stopped, or null to keep going. */
    fun reason(now: Long, startedAt: Long, lastActivity: Long): String? = when {
        now - lastActivity > SILENCE_MS -> "Stopped after 2 minutes of silence to save battery. Tap to listen again."
        now - startedAt > MAX_MS -> "Stopped after 15 minutes. Tap to listen again."
        else -> null
    }
}

/** Plain-language explanations for the speech recognizer's error codes. */
object SpeechErrors {
    const val NOTHING_HEARD = "I did not hear anything. Tap again and speak a little closer."

    fun explain(code: Int, language: String = "this language", needsOfflineHint: String = "Get offline speech in Translate > Languages."): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> NOTHING_HEARD
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "The phone's speech service needs internet to understand $language. $needsOfflineHint"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "This phone has no speech recognition for $language yet. $needsOfflineHint"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed. Allow it in the phone's settings."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> "The speech service is busy. Wait a moment and try again."
        SpeechRecognizer.ERROR_AUDIO -> "The microphone could not be used. Is another app using it?"
        else -> "Speech recognition failed (code $code). Try again."
    }
}
