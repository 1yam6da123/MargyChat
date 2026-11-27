package com.lyambda123.margychat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupNavigationTest {
    @Test
    fun blankWindowCanReceiveDelayedGoogleAndTelegramLinks() {
        for (address in listOf("https://accounts.google.com/o/oauth2/v2/auth?state=example",
                "https://t.me/example_bot?start=abc", "tg://resolve?domain=example_bot&start=abc")) {
            val opened = mutableListOf<String>()
            val popup = PopupNavigation { opened.add(it) }
            assertFalse(popup.intercept("about:blank"))
            assertTrue(opened.isEmpty())
            assertTrue(popup.intercept(address))
            assertTrue(popup.intercept(address))
            assertEquals(listOf(address), opened)
        }
    }

    @Test
    fun unsupportedDestinationsAreBlockedAndDoNotConsumeTheWindow() {
        val opened = mutableListOf<String>()
        val popup = PopupNavigation { opened.add(it) }
        for (address in listOf("javascript:void(0)", "intent://example", "file:///private",
                "https://", "https://user@example.com/", "https:relative")) {
            assertTrue(popup.intercept(address))
        }
        assertTrue(opened.isEmpty())
        assertTrue(popup.intercept("https://example.com/"))
        assertEquals(listOf("https://example.com/"), opened)
    }
}
