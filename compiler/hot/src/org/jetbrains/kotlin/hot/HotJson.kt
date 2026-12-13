/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

/**
 * A minimal, strict JSON reader for the hot project descriptor and the control RPC bodies.
 * Hand-written on purpose: the hot module deliberately has no dependencies beyond the
 * compiler itself, and the descriptor format is small and fixed.
 *
 * Supported: objects, arrays, strings (with escapes), integers, booleans and null.
 * Anything else is a hard error — a malformed descriptor must never start a half-configured
 * daemon.
 */
internal object HotJson {

    fun parse(text: String): Any? = Reader(text).run {
        val value = parseValue()
        skipWhitespace()
        require(atEnd()) { "Trailing characters after JSON value at offset $offset" }
        value
    }

    private class Reader(private val text: String) {
        var offset: Int = 0

        fun atEnd(): Boolean = offset >= text.length

        fun skipWhitespace() {
            while (offset < text.length && text[offset].isWhitespace()) offset++
        }

        fun parseValue(): Any? {
            skipWhitespace()
            require(!atEnd()) { "Unexpected end of JSON at offset $offset" }
            return when (val c = text[offset]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> {
                    require(c == '-' || c.isDigit()) { "Unexpected character '$c' at offset $offset" }
                    parseNumber()
                }
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            require(text.regionMatches(offset, word, 0, word.length)) { "Invalid literal at offset $offset" }
            offset += word.length
            return value
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                offset++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                result[key] = parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> offset++
                    '}' -> {
                        offset++
                        return result
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at offset $offset")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                offset++
                return result
            }
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> offset++
                    ']' -> {
                        offset++
                        return result
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at offset $offset")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val result = StringBuilder()
            while (true) {
                require(!atEnd()) { "Unterminated string at offset $offset" }
                when (val c = text[offset++]) {
                    '"' -> return result.toString()
                    '\\' -> {
                        require(!atEnd()) { "Unterminated escape at offset $offset" }
                        when (val e = text[offset++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                require(offset + 4 <= text.length) { "Truncated unicode escape at offset $offset" }
                                result.append(text.substring(offset, offset + 4).toInt(16).toChar())
                                offset += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$e' at offset ${offset - 1}")
                        }
                    }
                    else -> {
                        require(c.code >= 0x20) { "Raw control character in string at offset ${offset - 1}" }
                        result.append(c)
                    }
                }
            }
        }

        private fun parseNumber(): Long {
            val start = offset
            if (peek() == '-') offset++
            while (!atEnd() && text[offset].isDigit()) offset++
            val slice = text.substring(start, offset)
            require(slice.length > (if (slice.startsWith("-")) 1 else 0)) { "Invalid number at offset $start" }
            return slice.toLongOrNull() ?: throw IllegalArgumentException("Not an integer at offset $start: '$slice'")
        }

        private fun peek(): Char {
            require(!atEnd()) { "Unexpected end of JSON at offset $offset" }
            return text[offset]
        }

        private fun expect(c: Char) {
            require(peek() == c) { "Expected '$c' at offset $offset" }
            offset++
        }
    }

    /** Stringifies a value produced by [parse] (descriptor echo, status fragments). */
    fun write(value: Any?): String = StringBuilder().apply { writeValue(value) }.toString()

    private fun StringBuilder.writeKey(key: String) {
        writeString(key)
        append(':')
    }

    private fun StringBuilder.writeValue(value: Any?) {
        when (value) {
            null -> append("null")
            is String -> writeString(value)
            is Boolean -> append(value)
            is Int, is Long -> append(value)
            is Map<*, *> -> {
                append('{')
                var first = true
                for (entry in value.entries) {
                    if (!first) append(',')
                    first = false
                    writeKey(entry.key.toString())
                    writeValue(entry.value)
                }
                append('}')
            }
            is List<*> -> {
                append('[')
                var first = true
                for (v in value) {
                    if (!first) append(',')
                    first = false
                    writeValue(v)
                }
                append(']')
            }
            else -> throw IllegalArgumentException("Cannot write JSON for ${value::class.java}")
        }
    }

    private fun StringBuilder.writeString(s: String) {
        append('"')
        for (c in s) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }
}
