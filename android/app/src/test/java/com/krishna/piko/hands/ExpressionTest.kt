package com.krishna.piko.hands

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressionTest {
    @Test
    fun arithmetic() {
        assertEquals(20.0, Expression.evaluate("(2+3)*4"), 0.001)
        assertEquals(2.5, Expression.evaluate("10/4"), 0.001)
        assertEquals(2.0, Expression.evaluate("-3+5"), 0.001)
        assertEquals(36.0, Expression.evaluate("0.15*240"), 0.001)
    }
}
