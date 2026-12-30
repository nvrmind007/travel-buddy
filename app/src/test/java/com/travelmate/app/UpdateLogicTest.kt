package com.travelmate.app

import com.travelmate.app.update.UpdateLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    @Test fun readsTags() {
        assertEquals(listOf(0, 24, 0), UpdateLogic.parse("v0.24.0-36")!!.parts); assertEquals(36, UpdateLogic.parse("v0.24.0-36")!!.build)
        assertEquals(0, UpdateLogic.parse("1.2")!!.build); assertNull(UpdateLogic.parse("nightly")); assertNull(UpdateLogic.parse("v1.x"))
    }
    @Test fun newerVersionIsDetected() {
        assertTrue(UpdateLogic.isNewer("v0.24.0-36", "0.23.0", 35)); assertTrue(UpdateLogic.isNewer("v0.23.1", "0.23.0", 35))
        assertTrue(UpdateLogic.isNewer("v0.23.0-36", "0.23.0", 35)); assertTrue(UpdateLogic.isNewer("v1.0", "0.99.9", 99))
    }
    @Test fun sameOrOlderOrUnreadableIsNotNewer() {
        assertFalse(UpdateLogic.isNewer("v0.23.0-35", "0.23.0", 35)); assertFalse(UpdateLogic.isNewer("v0.22.9-99", "0.23.0", 35))
        assertFalse(UpdateLogic.isNewer("v0.23.0", "0.23.0", 35)); assertFalse(UpdateLogic.isNewer("beta", "0.23.0", 35)); assertFalse(UpdateLogic.isNewer("v9.0", "garbage", 1))
    }
    @Test fun readsGithubAnswer() {
        val json = """{"url":"https://api.github.com/x","html_url":"https:\/\/github.com\/nvrmind007\/travel-buddy\/releases\/tag\/v0.24.0-36","tag_name":"v0.24.0-36","author":{"html_url":"https://github.com/nvrmind007"}}"""
        val (tag, url) = UpdateLogic.readRelease(json)!!
        assertEquals("v0.24.0-36", tag); assertEquals("https://github.com/nvrmind007/travel-buddy/releases/tag/v0.24.0-36", url)
        assertNull(UpdateLogic.readRelease("{}"))
    }
    @Test fun onlyOwnReleasePagesAreOpened() {
        assertTrue(UpdateLogic.safeUrl("https://github.com/nvrmind007/travel-buddy/releases/tag/v1", "nvrmind007", "travel-buddy"))
        assertFalse(UpdateLogic.safeUrl("https://evil.example/releases/", "nvrmind007", "travel-buddy"))
        assertFalse(UpdateLogic.safeUrl("https://github.com/someone/else/releases/tag/v1", "nvrmind007", "travel-buddy"))
    }
}
