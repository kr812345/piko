package com.krishna.piko.loop

import org.junit.Assert.assertEquals
import org.junit.Test

class PriorMessagesTest {
    @Test
    fun wholeChatIsKeptWithoutTheOldTurnOrCharacterCap() {
        val prior = (1..12).map { index -> "you" to ("m".repeat(500) + index) }
        val messages = priorMessages(prior)
        assertEquals(12, messages.size)
        assertEquals(501, messages.first().content!!.length)
        assertEquals(prior.last().second, messages.last().content)
    }
}
