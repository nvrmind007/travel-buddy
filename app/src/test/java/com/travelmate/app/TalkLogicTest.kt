package com.travelmate.app

import com.travelmate.app.logic.SpeechErrors
import com.travelmate.app.logic.TalkFilter
import com.travelmate.app.logic.TalkIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkLogicTest {
    @Test fun emptyAndTinyFragmentsAreDropped() {
        assertFalse(TalkFilter.usable("", null, 0)); assertFalse(TalkFilter.usable("   ", null, 0))
        assertFalse(TalkFilter.usable("a", null, 0)); assertFalse(TalkFilter.usable("ok", null, 0))
        assertTrue(TalkFilter.usable("hello", null, 0)); assertTrue(TalkFilter.usable("gracias", null, 0))
    }

    @Test fun fillerSoundsAreDropped() {
        assertFalse(TalkFilter.usable("Um.", null, 0)); assertFalse(TalkFilter.usable("hmm", null, 0))
        assertFalse(TalkFilter.usable("Hmm...", null, 0)); assertFalse(TalkFilter.usable("The", null, 0))
    }

    @Test fun repeatedSentenceWithinSecondsIsDropped() {
        assertFalse(TalkFilter.usable("How much is this", "how much is this", 3_000))
        assertTrue("later it is a new question", TalkFilter.usable("How much is this", "how much is this", 20_000))
        assertTrue(TalkFilter.usable("How much is that", "how much is this", 3_000))
    }

    @Test fun twoCharacterChineseJapaneseKoreanIsKept() {
        assertTrue(TalkFilter.usable("你好", null, 0)); assertTrue(TalkFilter.usable("ありがとう", null, 0)); assertTrue(TalkFilter.usable("감사", null, 0))
        assertFalse("one character alone is too little", TalkFilter.usable("好", null, 0))
    }

    @Test fun hindiAndBanglaTextIsKept() {
        assertTrue(TalkFilter.usable("नमस्ते", null, 0)); assertTrue(TalkFilter.usable("ধন্যবাদ", null, 0))
    }

    @Test fun silenceStopsListening() {
        assertNull(TalkIdle.reason(now = 60_000, startedAt = 0, lastActivity = 0))
        assertNotNull(TalkIdle.reason(now = 130_000, startedAt = 0, lastActivity = 0))
        assertNull("speech keeps it alive", TalkIdle.reason(now = 130_000, startedAt = 0, lastActivity = 100_000))
    }

    @Test fun neverListensForeverEvenWithSpeech() {
        assertTrue(TalkIdle.reason(now = 16 * 60_000, startedAt = 0, lastActivity = 16 * 60_000 - 1_000)!!.contains("15 minutes"))
    }

    @Test fun errorsAreExplainedInPlainWords() {
        assertEquals(SpeechErrors.NOTHING_HEARD, SpeechErrors.explain(7))           // ERROR_NO_MATCH
        assertTrue(SpeechErrors.explain(2).contains("internet"))                    // ERROR_NETWORK
        assertTrue(SpeechErrors.explain(12).contains("no speech recognition"))      // ERROR_LANGUAGE_NOT_SUPPORTED
        assertTrue("the message names the language", SpeechErrors.explain(12, "Spanish").contains("for Spanish yet"))
        assertTrue(SpeechErrors.explain(2, "English", "Check the Google app.").contains("understand English. Check the Google app."))
        assertTrue(SpeechErrors.explain(9).contains("Microphone permission"))       // ERROR_INSUFFICIENT_PERMISSIONS
        assertTrue(SpeechErrors.explain(999).contains("999"))
    }
}
