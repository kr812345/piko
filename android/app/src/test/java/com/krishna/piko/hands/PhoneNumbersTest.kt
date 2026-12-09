package com.krishna.piko.hands

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneNumbersTest {
    @Test
    fun stripsSpacesAndSeparators() {
        assertEquals("+919876543210", PhoneNumbers.normalizeDialable("+91 98765 43210"))
        assertEquals("+919876543210", PhoneNumbers.normalizeDialable("+91-98765-43210"))
        assertEquals("5551234567", PhoneNumbers.normalizeDialable("(555) 123-4567"))
    }
}