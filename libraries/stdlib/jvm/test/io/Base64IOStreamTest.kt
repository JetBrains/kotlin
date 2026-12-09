/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.io

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.decodingWith
import kotlin.io.encoding.encodingWith
import kotlin.random.Random
import kotlin.test.*

class Base64IOStreamTest {

    private fun testCoding(base64: Base64, text: String, encodedText: String) {
        val encodedBytes = ByteArray(encodedText.length) { encodedText[it].code.toByte() }
        val bytes = ByteArray(text.length) { text[it].code.toByte() }
        encodedBytes.inputStream().decodingWith(base64).use { inputStream ->
            assertEquals(text, inputStream.reader().readText())
        }
        encodedBytes.inputStream().decodingWith(base64).use { inputStream ->
            assertContentEquals(bytes, inputStream.readBytes())
        }
        ByteArrayOutputStream().let { outputStream ->
            outputStream.encodingWith(base64).use {
                it.write(bytes)
            }
            assertContentEquals(encodedBytes, outputStream.toByteArray())
        }
    }

    @Test
    fun base64() {
        fun testBase64(text: String, encodedText: String) {
            testCoding(Base64, text, encodedText)
            testCoding(Base64.Mime, text, encodedText)
        }

        testBase64("", "")
        testBase64("f", "Zg==")
        testBase64("fo", "Zm8=")
        testBase64("foo", "Zm9v")
        testBase64("foob", "Zm9vYg==")
        testBase64("fooba", "Zm9vYmE=")
        testBase64("foobar", "Zm9vYmFy")
    }

    @Test
    fun readDifferentOffsetAndLength() {
        val repeat = 10_000
        val symbols = "Zm9vYmFy".repeat(repeat) + "Zm8="
        val expected = "foobar".repeat(repeat) + "fo"

        val bytes = ByteArray(expected.length)

        symbols.byteInputStream().decodingWith(Base64).use { input ->
            var read = 0
            repeat(6) {
                bytes[read++] = input.read().toByte()
            }

            var toRead = 1
            while (read < bytes.size) {
                val length = minOf(toRead, bytes.size - read)
                val result = input.read(bytes, read, length)

                assertEquals(length, result)

                read += result
                toRead += toRead * 10 / 9
            }

            assertEquals(-1, input.read(bytes))
            assertEquals(-1, input.read())
            assertEquals(expected, bytes.decodeToString())
        }
    }

    @Test
    fun readDifferentOffsetAndLengthMime() {
        val repeat = 10_000
        for ([codec, lineLength] in listOf(Base64.Mime to 76, Base64.Pem to 64)) {
            val symbols = ("Zm9vYmFy".repeat(repeat) + "Zm8=").chunked(lineLength).joinToString(separator = "\r\n")
            val expected = "foobar".repeat(repeat) + "fo"

            val bytes = ByteArray(expected.length)
            symbols.byteInputStream().decodingWith(codec).use { input ->
                var read = 0
                repeat(6) {
                    bytes[read++] = input.read().toByte()
                }

                var toRead = 1
                while (read < bytes.size) {
                    val length = minOf(toRead, bytes.size - read)
                    val result = input.read(bytes, read, length)

                    assertEquals(length, result)

                    read += result
                    toRead += toRead * 10 / 9
                }

                assertEquals(-1, input.read(bytes))
                assertEquals(-1, input.read())
                assertEquals(expected, bytes.decodeToString())
            }
        }
    }

    @Test
    fun writeDifferentOffsetAndLength() {
        val repeat = 10_000
        val bytes = ("foobar".repeat(repeat) + "fo").encodeToByteArray()
        val expected = "Zm9vYmFy".repeat(repeat) + "Zm8="

        val underlying = ByteArrayOutputStream()

        underlying.encodingWith(Base64).use { output ->
            var written = 0
            repeat(8) {
                output.write(bytes[written++].toInt())
            }
            var toWrite = 1
            while (written < bytes.size) {
                val length = minOf(toWrite, bytes.size - written)
                output.write(bytes, written, length)

                written += length
                toWrite += toWrite * 10 / 9
            }
        }

        assertEquals(expected, underlying.toString())
    }

    @Test
    fun writeDifferentOffsetAndLengthMime() {
        val repeat = 10_000
        for ([codec, lineLength] in listOf(Base64.Mime to 76, Base64.Pem to 64)) {
            val bytes = ("foobar".repeat(repeat) + "fo").encodeToByteArray()
            val expected = ("Zm9vYmFy".repeat(repeat) + "Zm8=").chunked(lineLength).joinToString(separator = "\r\n")

            val underlying = ByteArrayOutputStream()

            underlying.encodingWith(codec).use { output ->
                var written = 0
                repeat(8) {
                    output.write(bytes[written++].toInt())
                }
                var toWrite = 1
                while (written < bytes.size) {
                    val length = minOf(toWrite, bytes.size - written)
                    output.write(bytes, written, length)

                    written += length
                    toWrite += toWrite * 10 / 9
                }
            }

            assertEquals(expected, underlying.toString())
        }
    }


    @Test
    fun inputStreamClosesUnderlying() {
        val underlying = object : InputStream() {
            var isClosed: Boolean = false

            override fun close() {
                isClosed = true
                super.close()
            }

            override fun read(): Int {
                return 0
            }
        }
        val wrapper = underlying.decodingWith(Base64)
        wrapper.close()
        assertTrue(underlying.isClosed)
    }

    @Test
    fun outputStreamClosesUnderlying() {
        val underlying = object : OutputStream() {
            var isClosed: Boolean = false

            override fun close() {
                isClosed = true
                super.close()
            }

            override fun write(b: Int) {
                // ignore
            }
        }
        val wrapper = underlying.encodingWith(Base64)
        wrapper.close()
        assertTrue(underlying.isClosed)
    }


    @Test
    fun correctPadding() {
        val inputStream = "Zg==Zg==".byteInputStream()
        val wrapper = inputStream.decodingWith(Base64)

        wrapper.use {
            assertEquals('f'.code, it.read())
            assertEquals(-1, it.read())
            assertEquals(-1, it.read())

            // in the wrapped IS the chars after the padding are not consumed
            assertContentEquals("Zg==".toByteArray(), inputStream.readBytes())
        }

        assertFailsWith<IOException> {
            wrapper.read()
        }
    }


    @Test
    fun correctPaddingMime() {
        val inputStream = "Zg==Zg==".byteInputStream()
        val wrapper = inputStream.decodingWith(Base64.Mime)

        wrapper.use {
            assertEquals('f'.code, it.read())
            assertEquals(-1, it.read())
            assertEquals(-1, it.read())

            // in the wrapped IS the chars after the padding are not consumed
            assertContentEquals("Zg==".toByteArray(), inputStream.readBytes())
        }

        // closed
        assertFailsWith<IOException> {
            wrapper.read()
        }
    }

    @Test
    fun illegalSymbol() {
        val inputStream = "Zm\u00FF9vYg==".byteInputStream()
        val wrapper = inputStream.decodingWith(Base64)

        wrapper.use {
            // one group of 4 symbols is read for decoding, that group includes illegal '\u00FF'
            assertFailsWith<IllegalArgumentException> {
                it.read()
            }
        }

        // closed
        assertFailsWith<IOException> {
            wrapper.read()
        }
    }

    @Test
    fun illegalSymbolMime() {
        val inputStream = "Zm\u00FF9vYg==".byteInputStream()
        val wrapper = inputStream.decodingWith(Base64.Mime)

        wrapper.use {
            assertEquals('f'.code, it.read())
            assertEquals('o'.code, it.read())
            assertEquals('o'.code, it.read())
            assertEquals('b'.code, it.read())
            assertEquals(-1, it.read())
            assertEquals(-1, it.read())
        }

        // closed
        assertFailsWith<IOException> {
            wrapper.read()
        }
    }

    @Test
    fun incorrectPadding() {
        for (base64 in listOf(Base64, Base64.Mime)) {
            val inputStream = "Zm9vZm=9v".byteInputStream()
            val wrapper = inputStream.decodingWith(base64)

            wrapper.use {
                assertEquals('f'.code, it.read())
                assertEquals('o'.code, it.read())
                assertEquals('o'.code, it.read())

                // the second group is incorrectly padded
                assertFailsWith<IllegalArgumentException> {
                    it.read()
                }
            }

            // closed
            assertFailsWith<IOException> {
                wrapper.read()
            }
        }
    }

    @Test
    fun withoutPadding() {
        for (base64 in listOf(Base64, Base64.Mime)) {
            for (paddingOption in Base64.PaddingOption.entries) {
                val configuredBase64 = base64.withPadding(paddingOption)

                val inputStream = "Zm9vYg".byteInputStream()
                val wrapper = inputStream.decodingWith(configuredBase64)

                wrapper.use {
                    assertEquals('f'.code, it.read())
                    assertEquals('o'.code, it.read())
                    assertEquals('o'.code, it.read())

                    if (paddingOption == Base64.PaddingOption.PRESENT) {
                        assertFailsWith<IllegalArgumentException> { it.read() }
                    } else {
                        assertEquals('b'.code, it.read())
                        assertEquals(-1, it.read())
                        assertEquals(-1, it.read())
                    }
                }

                // closed
                assertFailsWith<IOException> {
                    wrapper.read()
                }
            }
        }
    }

    private val paddingTestSchemes = listOf(Base64, Base64.UrlSafe, Base64.Mime, Base64.Pem)

    private fun encodeWithStream(base64: Base64, writes: (OutputStream) -> Unit): String {
        var isUnderlyingClosed = false
        val outputStream = object : ByteArrayOutputStream() {
            override fun close() {
                isUnderlyingClosed = true
                super.close()
            }
        }
        outputStream.encodingWith(base64).use(writes)
        assertTrue(isUnderlyingClosed, "The underlying stream must be closed")
        return outputStream.toString(Charsets.ISO_8859_1.name())
    }

    @Test
    fun withoutPaddingEncode() {
        for (base64 in paddingTestSchemes) {
            for (paddingOption in Base64.PaddingOption.entries) {
                val configuredBase64 = base64.withPadding(paddingOption)
                for (size in 0..7) {
                    val bytes = ByteArray(size) { (it + 1).toByte() }
                    val actual = encodeWithStream(configuredBase64) { it.write(bytes) }
                    assertEquals(configuredBase64.encode(bytes), actual, "$paddingOption, size: $size")
                }
            }
        }
    }

    @Test
    fun withoutPaddingEncodeSeveralWrites() {
        // Trailing bytes left by one write are encoded by the next write or by close
        val writeSizes = listOf(
            listOf(1, 1), listOf(1, 1, 1), listOf(2, 2), listOf(1, 2), listOf(2, 1),
            listOf(1, 1, 1, 1), listOf(2, 2, 2), listOf(1, 5), listOf(2, 4, 1), listOf(4, 1, 1, 1),
        )
        for (base64 in paddingTestSchemes) {
            for (paddingOption in Base64.PaddingOption.entries) {
                val configuredBase64 = base64.withPadding(paddingOption)
                for (sizes in writeSizes) {
                    val bytes = ByteArray(sizes.sum()) { (it + 1).toByte() }
                    val actual = encodeWithStream(configuredBase64) { output ->
                        var offset = 0
                        for (size in sizes) {
                            output.write(bytes, offset, size)
                            offset += size
                        }
                    }
                    assertEquals(configuredBase64.encode(bytes), actual, "$paddingOption, writes: $sizes")
                }
            }
        }
    }

    @Test
    fun withoutPaddingEncodeSingleByteWrites() {
        for (base64 in paddingTestSchemes) {
            for (paddingOption in Base64.PaddingOption.entries) {
                val configuredBase64 = base64.withPadding(paddingOption)
                for (size in 0..7) {
                    val bytes = ByteArray(size) { (it + 1).toByte() }
                    val actual = encodeWithStream(configuredBase64) { output ->
                        bytes.forEach { output.write(it.toInt()) }
                    }
                    assertEquals(configuredBase64.encode(bytes), actual, "$paddingOption, size: $size")
                }
            }
        }
    }

    @Test
    fun withoutPaddingEncodeMimeLineBreaks() {
        // Trailing bytes encoded right before, at and after a line break
        for ([codec, lineLength] in listOf(Base64.Mime to 76, Base64.Pem to 64)) {
            val bytesPerLine = lineLength / 4 * 3
            for (paddingOption in Base64.PaddingOption.entries) {
                val configuredBase64 = codec.withPadding(paddingOption)
                for (size in (bytesPerLine - 2..bytesPerLine + 2) + (2 * bytesPerLine - 2..2 * bytesPerLine + 2)) {
                    val bytes = ByteArray(size) { (it + 1).toByte() }
                    val expected = configuredBase64.encode(bytes)
                    val message = "$codec, $paddingOption, size: $size"

                    assertEquals(expected, encodeWithStream(configuredBase64) { it.write(bytes) }, message)
                    assertEquals(expected, encodeWithStream(configuredBase64) { output ->
                        bytes.forEach { output.write(it.toInt()) }
                    }, message)
                    assertEquals(expected, encodeWithStream(configuredBase64) { output ->
                        for (offset in bytes.indices step 2) {
                            output.write(bytes, offset, minOf(2, size - offset))
                        }
                    }, message)
                }
            }
        }
    }

    @Test
    fun outputStreamClosesUnderlyingWhenWriteFails() {
        var isUnderlyingClosed = false
        val underlying = object : OutputStream() {
            override fun write(b: Int) = throw IOException("write failed")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("write failed")
            override fun close() {
                isUnderlyingClosed = true
            }
        }
        val encodingStream = underlying.encodingWith(Base64)
        encodingStream.write(1)

        val exception = assertFailsWith<IOException> { encodingStream.close() }
        assertEquals("write failed", exception.message)
        assertTrue(isUnderlyingClosed)

        // Closing again does nothing
        encodingStream.close()
    }

    @Test
    fun outputStreamCloseFailurePropagates() {
        val written = ByteArrayOutputStream()
        val underlying = object : OutputStream() {
            override fun write(b: Int) = written.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = written.write(b, off, len)
            override fun close() = throw IOException("close failed")
        }
        val encodingStream = underlying.encodingWith(Base64)
        encodingStream.write(1)

        val exception = assertFailsWith<IOException> { encodingStream.close() }
        assertEquals("close failed", exception.message)
        assertEquals(Base64.encode(byteArrayOf(1)), written.toString(Charsets.ISO_8859_1.name()))

        // Closing again does nothing
        encodingStream.close()
    }

    @Test
    fun outputStreamCloseFailureIsSuppressed() {
        val underlying = object : OutputStream() {
            override fun write(b: Int) = throw IOException("write failed")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("write failed")
            override fun close() = throw IOException("close failed")
        }
        val encodingStream = underlying.encodingWith(Base64)
        encodingStream.write(1)

        val exception = assertFailsWith<IOException> { encodingStream.close() }
        assertEquals("write failed", exception.message)
        assertEquals(listOf("close failed"), exception.suppressed.map { it.message })
    }

    @Test
    fun nonZeroPadBits() {
        for (base64 in listOf(Base64, Base64.Mime)) {
            val inputStream = "Zm9=".byteInputStream()
            val wrapper = inputStream.decodingWith(base64)

            wrapper.use {
                assertFailsWith<IllegalArgumentException> { it.read() }
            }

            // closed
            assertFailsWith<IOException> {
                wrapper.read()
            }
        }
    }

    @Test
    fun separatedPadSymbols() {
        val inputStream = "Zm9vYg=[,.|^&*@#]=".byteInputStream()
        val wrapper = inputStream.decodingWith(Base64)

        wrapper.use {
            assertEquals('f'.code, it.read())
            assertEquals('o'.code, it.read())
            assertEquals('o'.code, it.read())

            // the second group contains illegal symbols
            assertFailsWith<IllegalArgumentException> {
                it.read()
            }
        }

        // closed
        assertFailsWith<IOException> {
            wrapper.read()
        }
    }

    @Test
    fun separatedPadSymbolsMime() {
        val inputStream = "Zm9vYg=[,.|^&*@#]=".byteInputStream()
        val wrapper = inputStream.decodingWith(Base64.Mime)

        wrapper.use {
            assertEquals('f'.code, it.read())
            assertEquals('o'.code, it.read())
            assertEquals('o'.code, it.read())
            assertEquals('b'.code, it.read())
            assertEquals(-1, it.read())
            assertEquals(-1, it.read())
        }

        // closed
        assertFailsWith<IOException> {
            wrapper.read()
        }
    }

    @Test
    fun kt92157() {
        "AAA=".byteInputStream().decodingWith(Base64).use {
            val buffer = byteArrayOf(0)
            val decoded = ArrayList<Byte>()
            while (it.read(buffer, 0, 1) != -1) {
                decoded.add(buffer[0])
            }
            assertContentEquals(byteArrayOf(0, 0), decoded.toByteArray())
        }

        val expected = Random(42).nextBytes(16_385)
        val actual = Base64.encode(expected).byteInputStream().decodingWith(Base64).use { it.readBytes() }
        assertContentEquals(expected, actual)
    }
}
