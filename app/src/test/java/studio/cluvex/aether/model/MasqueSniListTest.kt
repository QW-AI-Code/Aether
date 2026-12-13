package studio.cluvex.aether.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.8.0 (ticket #151): the MASQUE server-name list. */
class MasqueSniListTest {

    @Test fun `default is chatgpt and the five defaults in order`() {
        assertEquals("chatgpt.com", MasqueSniList.DEFAULT_SNI)
        assertEquals(
            listOf("chatgpt.com", "www.chatgpt.com", "chat.openai.com", "speed.cloudflare.com", "www.speedtest.net"),
            MasqueSniList.DEFAULTS,
        )
        assertEquals(MasqueSniList.DEFAULT_TEXT, ConnectionProfile().masqueSniList)
    }

    @Test fun `blank duplicate and invalid entries are dropped`() {
        val raw = "chatgpt.com\n\n CHATGPT.com \nbad name\n1.2.3.4\nspeed.cloudflare.com.\n-x.com\nx-.com"
        assertEquals(listOf("chatgpt.com", "speed.cloudflare.com"), MasqueSniList.parse(raw))
        assertTrue(MasqueSniList.invalidEntries(raw).containsAll(listOf("bad", "name", "1.2.3.4", "-x.com")))
    }

    @Test fun `an empty list falls back to the defaults`() {
        assertEquals(MasqueSniList.DEFAULTS, MasqueSniList.effective(""))
        assertEquals(MasqueSniList.DEFAULTS, MasqueSniList.effective(" \n \n"))
    }

    @Test fun `suggested names merge without duplicates`() {
        val merged = MasqueSniList.parse(MasqueSniList.merge(MasqueSniList.DEFAULT_TEXT, MasqueSniList.SUGGESTED))
        assertEquals(merged.distinct(), merged)
        assertTrue(merged.containsAll(listOf("tcr9i.chat.openai.com", "grok.com", "github.com", "npmjs.com")))
        assertEquals("chatgpt.com", merged.first())
    }

    @Test fun `blocked names go last and the remembered one first`() {
        val names = listOf("a.com", "b.com", "c.com", "d.com")
        val ordered = MasqueSniList.order(names, remembered = "d.com", passed = setOf("c.com"), blocked = setOf("a.com"))
        assertEquals(listOf("d.com", "c.com", "b.com", "a.com"), ordered)
        // A remembered name that is blocked now is not put first.
        assertEquals("b.com", MasqueSniList.order(names, "a.com", emptySet(), setOf("a.com")).first())
    }

    @Test fun `host name validation`() {
        assertTrue(MasqueSniList.isValidName("www.speedtest.net"))
        assertFalse(MasqueSniList.isValidName("localhost"))
        assertFalse(MasqueSniList.isValidName("a b.com"))
        assertFalse(MasqueSniList.isValidName("a".repeat(64) + ".com"))
    }
}
