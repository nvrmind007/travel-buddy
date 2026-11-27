package com.travelmate.app.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.travelmate.app.logic.SpeechErrors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * One spoken turn at a time, started and ended by a button press. The microphone is on only while a turn is running, the
 * screen is open, and the phone's microphone indicator shows. Audio is never kept: only text comes out.
 *
 * Uses the downloaded offline model when there is one for the language, otherwise the phone's own speech service.
 * Every callback arrives on the main thread. Create it and call it from the main thread.
 */
class PushToTalk(private val ctx: Context) {
    class Listener(
        val onPartial: (String) -> Unit,
        val onFinal: (String) -> Unit,
        val onError: (String) -> Unit,
        val onLevel: (Float) -> Unit = {},
    )

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var recognizer: SpeechRecognizer? = null
    private var vosk: VoskSession? = null
    private var session = 0                 // a new number per turn, so a late callback from an old turn is ignored
    private var delivered = true
    private var heardSoFar = ""             // offline engine: finished phrases of this turn
    private var latest = ""                 // the newest partial text, used if you finish early
    private var finish: Runnable? = null

    var listening = false
        private set

    private var langName = ""
    private var hint = "Get offline speech in Translate > Languages."

    /** [languageName] is used in plain-language error messages, e.g. "Spanish" or "English". */
    fun start(lang: String, l: Listener, languageName: String = lang) {
        cancel()
        langName = languageName
        hint = if (lang == "en") "Check that the Google app is installed and up to date, and try again with internet." else "Get offline speech in Translate > Languages."
        val id = ++session
        delivered = false; heardSoFar = ""; latest = ""; listening = true

        fun deliver(text: String) {
            main.post {
                if (id != session || delivered) return@post
                delivered = true; listening = false; release()
                val t = text.trim()
                if (t.isEmpty()) l.onError(SpeechErrors.NOTHING_HEARD) else l.onFinal(t)
            }
        }
        fun fail(message: String) {
            main.post {
                if (id != session || delivered) return@post
                delivered = true; listening = false; release(); l.onError(message)
            }
        }

        // never wait forever: after 25 seconds finish with whatever was heard
        main.postDelayed({ if (id == session && !delivered) stopNow() }, MAX_TURN_MS)

        if (SpeechPrefs.useOffline(ctx, lang)) startOffline(lang, id, l, ::deliver, ::fail) else startSystem(lang, id, l, ::deliver, ::fail)
    }

    /** Finish the turn now (a second tap): whatever has been heard is used. */
    fun stopNow() {
        if (!listening) return
        val rec = recognizer
        if (rec != null) { runCatching { rec.stopListening() }; return }           // the results arrive through the listener
        // offline engine: use what we have
        pendingDeliver?.invoke((heardSoFar + " " + latest).trim())
    }

    /** Throw the turn away (leaving the screen, starting another turn). */
    fun cancel() {
        session++; delivered = true; listening = false
        main.removeCallbacksAndMessages(null)
        release()
    }

    fun shutdown() { cancel(); scope.cancel() }

    // ---------------------------------------------------------------- offline model
    private var pendingDeliver: ((String) -> Unit)? = null

    private fun startOffline(lang: String, id: Int, l: Listener, deliver: (String) -> Unit, fail: (String) -> Unit) {
        pendingDeliver = deliver
        scope.launch {
            val s = VoskSession.start(
                ctx, lang,
                onFinal = { text ->
                    main.post {
                        if (id != session || delivered) return@post
                        heardSoFar = (heardSoFar + " " + text).trim(); latest = ""
                        l.onPartial(heardSoFar)
                        // a pause is not the end: wait a moment for more before finishing the turn
                        finish?.let(main::removeCallbacks)
                        finish = Runnable { deliver(heardSoFar) }.also { main.postDelayed(it, END_PAUSE_MS) }
                    }
                },
                onPartial = { text ->
                    main.post {
                        if (id != session || delivered) return@post
                        finish?.let(main::removeCallbacks); finish = null          // still talking
                        latest = text; l.onPartial((heardSoFar + " " + text).trim()); l.onLevel(0.8f)
                        main.postDelayed({ if (id == session && !delivered) l.onLevel(0.2f) }, 300)
                    }
                },
                onError = { fail(it) },
            )
            main.post { if (id != session || delivered) s?.stop() else vosk = s }
        }
    }

    // ---------------------------------------------------------------- the phone's speech service
    private fun startSystem(lang: String, id: Int, l: Listener, deliver: (String) -> Unit, fail: (String) -> Unit) {
        val rec = when {
            Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) -> SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            SpeechRecognizer.isRecognitionAvailable(ctx) -> SpeechRecognizer.createSpeechRecognizer(ctx)
            else -> { fail("This phone has no speech recognition. Install or update the Google app, or get offline speech in Translate > Languages."); return }
        }
        pendingDeliver = deliver
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                deliver(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: latest)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                latest = t; main.post { if (id == session && !delivered) l.onPartial(t) }
            }
            override fun onError(error: Int) {
                // if something was already heard, use it rather than complaining
                if (latest.isNotBlank() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) deliver(latest)
                else fail(SpeechErrors.explain(error, langName, hint))
            }
            override fun onRmsChanged(rmsdB: Float) { main.post { if (id == session && !delivered) l.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) } }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
        runCatching { rec.startListening(i) }.onFailure { fail("Could not start listening: ${it.message}") }
    }

    private fun release() {
        runCatching { recognizer?.destroy() }; recognizer = null
        vosk?.stop(); vosk = null
        finish?.let(main::removeCallbacks); finish = null
        pendingDeliver = null
    }

    private companion object {
        const val MAX_TURN_MS = 25_000L
        const val END_PAUSE_MS = 1_100L
    }
}
