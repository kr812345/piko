package com.krishna.piko.hands

object Expression {
    fun evaluate(source: String): Double {
        val parser = Parser(source)
        val value = parser.parseExpression()
        parser.skip()
        if (!parser.end()) error("Could not read the rest of the expression")
        return value
    }

    private class Parser(private val source: String) {
        private var index = 0

        fun end(): Boolean = index >= source.length

        fun skip() {
            while (!end() && source[index].isWhitespace()) index += 1
        }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skip()
                value = when {
                    match('+') -> value + parseTerm()
                    match('-') -> value - parseTerm()
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseUnary()
            while (true) {
                skip()
                value = when {
                    match('*') -> value * parseUnary()
                    match('/') -> {
                        val right = parseUnary()
                        if (right == 0.0) error("Division by zero")
                        value / right
                    }
                    match('%') -> {
                        val right = parseUnary()
                        if (right == 0.0) error("Division by zero")
                        value % right
                    }
                    else -> return value
                }
            }
        }

        private fun parseUnary(): Double {
            skip()
            if (match('-')) return -parseUnary()
            if (match('+')) return parseUnary()
            return parsePrimary()
        }

        private fun parsePrimary(): Double {
            skip()
            if (match('(')) {
                val value = parseExpression()
                skip()
                if (!match(')')) error("Missing closing parenthesis")
                return value
            }
            val start = index
            if (!end() && (source[index].isDigit() || source[index] == '.')) {
                while (!end() && (source[index].isDigit() || source[index] == '.')) index += 1
                return source.substring(start, index).toDouble()
            }
            error("Expected a number")
        }

        private fun match(char: Char): Boolean {
            skip()
            if (!end() && source[index] == char) {
                index += 1
                return true
            }
            return false
        }
    }
}
