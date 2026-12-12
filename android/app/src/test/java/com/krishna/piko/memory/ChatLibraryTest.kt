package com.krishna.piko.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChatLibraryTest {
    @Test
    fun legacyTranscriptBecomesOneChatWithTheFullText() {
        val root = File.createTempFile("piko-chats", "").apply {
            delete()
            mkdirs()
        }
        val longQuestion = "remember the whole story " + "x".repeat(500)
        ChatHistory.default(root).append("you", longQuestion)
        ChatHistory.default(root).append("piko", "got it")

        val library = ChatLibrary(root)
        val chats = library.summaries()

        assertEquals(1, chats.size)
        assertTrue(chats[0].title.startsWith("remember the whole story"))
        val loaded = library.load(chats[0].id)
        assertEquals(2, loaded.size)
        assertEquals(longQuestion, loaded[0].text)
        assertFalse(File(root, ChatHistory.FILE_NAME).exists())
    }

    @Test
    fun deleteRemovesOnlyThatChat() {
        val root = File.createTempFile("piko-chats", "").apply {
            delete()
            mkdirs()
        }
        val library = ChatLibrary(root)
        val first = library.create()
        val second = library.create()
        library.save(first.id, listOf(ChatHistory.Bubble("you", "alpha", 1L)))
        library.save(second.id, listOf(ChatHistory.Bubble("you", "beta", 2L)))

        library.delete(first.id)

        val left = library.summaries()
        assertEquals(listOf(second.id), left.map { it.id })
        assertEquals("beta", library.load(second.id).single().text)
        assertTrue(library.load(first.id).isEmpty())
    }
}
