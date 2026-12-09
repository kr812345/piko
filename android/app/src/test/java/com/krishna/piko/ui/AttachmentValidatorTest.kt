package com.krishna.piko.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentValidatorTest {
    @Test
    fun acceptsImagesAndDocuments() {
        assertTrue(AttachmentValidator.mimeAllowed("image/png"))
        assertTrue(AttachmentValidator.mimeAllowed("application/pdf"))
        assertTrue(AttachmentValidator.mimeAllowed("text/plain"))
        assertTrue(
            AttachmentValidator.mimeAllowed(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ),
        )
    }

    @Test
    fun rejectsUnknownTypes() {
        assertFalse(AttachmentValidator.mimeAllowed("application/zip"))
        assertFalse(AttachmentValidator.mimeAllowed("video/mp4"))
        assertFalse(AttachmentValidator.mimeAllowed(null))
        assertFalse(AttachmentValidator.mimeAllowed(""))
    }

    @Test
    fun multimodalNotSupportedYet() {
        assertFalse(AttachmentValidator.multimodalSupported())
    }
}
