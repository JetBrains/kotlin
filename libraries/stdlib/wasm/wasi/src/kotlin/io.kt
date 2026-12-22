/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalUnsignedTypes::class)

package kotlin.io

import stdlib.wit.bindings.Streams
import stdlib.wit.bindings.runtime.ComponentException

private const val BUFFER_SIZE: Int = 32

private const val CR: Byte = 0x0D.toByte()
private const val LF: Byte = 0x0A.toByte()

// TODO(KT-93097): stream error tests
private fun <T> Result<T>.getOrThrowWasiError(message: String): T =
    getOrElse { throwable ->
        // -> we know this result's error is a ComponentException carrying a Streams.StreamError
        assert(throwable is ComponentException)
        assert((throwable as ComponentException).value is Streams.StreamError)

        val detail = when (val error = (throwable.value as Streams.StreamError)) {
            // we need to .use the error value, in order to release the WIT resource
            is Streams.StreamError.LastOperationFailed -> error.value.use { it.toDebugString() }
            Streams.StreamError.Closed -> "The stream is closed"
        }
        throw WasiIOException("$message: $detail")
    }

private fun Result<Unit>.throwOnError(message: String) = getOrThrowWasiError(message)

private fun printImpl(
    message: String?,
    newLine: Boolean,
    useErrorStream: Boolean,
) {
    val data = message?.encodeToByteArray()
    val dataSize: ULong = data?.size?.toULong() ?: 0u
    val bytesToWrite: ULong = dataSize + (if (newLine) 1u else 0u)
    if (bytesToWrite == 0uL)
        return

    val ostream = if (useErrorStream)
        stdlib.wit.bindings.Stderr.getStderr()
    else
        stdlib.wit.bindings.Stdout.getStdout()

    ostream.use {
        var written = 0u.toULong()
        while (written < bytesToWrite) {
            val allowedBytesToWrite = ostream.checkWrite().getOrThrowWasiError("Cannot write to this stream")

            // NOTE: polling in this case is the correct behavior, also see wasi-libc: https://github.com/WebAssembly/wasi-libc/blob/79c1a738e1b3df432545666a1a579c49a82b4514/libc-bottom-half/sources/file_utils.c#L487
            if (allowedBytesToWrite == 0uL)
                continue

            val remainingBytesToWrite = bytesToWrite - written
            val actualBytesToWriteRightNow = minOf(remainingBytesToWrite, allowedBytesToWrite)

            val listToWrite = ArrayList<UByte>(actualBytesToWriteRightNow.toInt())
            for (i in written until written + actualBytesToWriteRightNow) {
                if (data != null && i < data.size.toULong()) {
                    // TODO(KT-93100): could optimize this to not use the high-level wit-bindgen generated write, but instead directly use the __wasm_import_write function and do canonical ABI related stuff by hand. Would save one set of list copies.
                    listToWrite.add(data[i.toInt()].toUByte())
                } else {
                    assert(newLine)
                    // NOTE: this also takes care of the case in which data was null to begin with
                    listToWrite.add('\n'.code.toUByte())
                }

            }

            // NOTE: does not flush, this is done manually after the loop
            // TODO(REVIEW): to optimize this, could perform an `ostream.blockingWriteAndFlush()` if this write is the last one, and less than 4096 bytes, then we wouldn't need the separate blockingFlush() call afterwards
            // NOTE: an error here can most likely only occur in a TOCTOU case, where, e.g., the stream has closed since we called `checkWrite()`
            ostream.write(listToWrite).throwOnError("WASI stream did not accept write, even though `checkWrite()` permitted it")

            written += actualBytesToWriteRightNow
        }

        // manually flush, as we can't rely on having written a newline at the end
        // NOTE: this result has a unit type on success, i.e. doesn't have a success value
        ostream.blockingFlush().throwOnError("WASI stream did not accept flush")
    }
}

internal actual fun printError(error: String?) {
    printImpl(error, useErrorStream = true, newLine = false)
}

/** Prints the line separator to the standard output stream. */
public actual fun println() {
    printImpl(null, useErrorStream = false, newLine = true)
}

/** Prints the given [message] and the line separator to the standard output stream. */
public actual fun println(message: Any?) {
    printImpl(message?.toString(), useErrorStream = false, newLine = true)
}

/** Prints the given [message] to the standard output stream. */
public actual fun print(message: Any?) {
    printImpl(message?.toString(), useErrorStream = false, newLine = false)
}

private fun wasiReadLineImpl(): ByteArray? {
    // use a list of fixed-size buffers to avoid too many copies
    // TODO(KT-93098): look into improving this
    val arrayBuffers = mutableListOf<ByteArray>()
    var currentBuffer = ByteArray(BUFFER_SIZE)
    var currentBufferIndex = 0

    stdlib.wit.bindings.Stdin.getStdin().use { stdinStr ->
        while (true) {
            // NOTE: we can only read one byte at a time, as we need to be able to detect a newline. We cannot "put back" any bytes into the stream, so reading anything more than the next \n would simply be incorrect
            //       (Also note that internally buffering the stream wouldn't help: a) we'd still consume it from the outside, and b) if the user accesses the stream through raw wasi calls, they won't see our Kotlin-specfic buffer)
            
            // TODO(KT-93100): reduce copies
            val ret = stdinStr.blockingRead(1u)
            if (ret.isFailure) {
                val componentExcn = ret.exceptionOrNull()!! as ComponentException
                val streamError = componentExcn.value as Streams.StreamError

                // end of file / stream otherwise closed
                // this is the exact case that the null return value represents here
                if (streamError == Streams.StreamError.Closed)
                    return null

                // this now always throws
                val _ = ret.getOrThrowWasiError("WASI stream read failed")
            }

            // TODO(REVIEW): Technically this is one check too much, as we already know ret.value is valid, so we could just do `ret as List<UByte>`. Just a big ugly
            val returnedListOfBytes = ret.getOrThrow()

            val readSize = returnedListOfBytes.size
            check(readSize == 0 || readSize == 1) { "Unexpected WASI result" }
            if (readSize == 0 && currentBufferIndex == 0 && arrayBuffers.isEmpty()) return null

            fun finish(): ByteArray {
                // don't put an ending CR (\r) of a potential \n\r into the buffer
                if (currentBufferIndex > 0 && currentBuffer[currentBufferIndex - 1] == CR) {
                    currentBufferIndex--
                }

                val resultSize = arrayBuffers.size * BUFFER_SIZE + currentBufferIndex
                val result = ByteArray(resultSize)
                // concatenate all the buffers together
                arrayBuffers.forEachIndexed { index, array ->
                    array.copyInto(destination = result, destinationOffset = index * BUFFER_SIZE)
                }
                currentBuffer.copyInto(
                    destination = result,
                    destinationOffset = arrayBuffers.size * BUFFER_SIZE,
                    endIndex = currentBufferIndex
                )
                return result
            }

            if (readSize == 0)
                return finish()

            // convert to Byte, which doesn't change the binary representation. This allows us to use ByteArray.decodeToString()
            val nextByte: Byte = returnedListOfBytes[0].toByte()
            if (nextByte == LF)
                return finish()

            if (currentBufferIndex >= BUFFER_SIZE) {
                // save the buffer as "done", and start reading into a new one
                arrayBuffers.add(currentBuffer)
                currentBuffer = ByteArray(BUFFER_SIZE)
                currentBufferIndex = 0
            }

            currentBuffer[currentBufferIndex] = nextByte
            currentBufferIndex++
        }
    }
}

/**
 * Reads a line of input from the standard input stream and returns it,
 * or throws a [RuntimeException] if EOF has already been reached when [readln] is called.
 *
 * LF or CRLF is treated as the line terminator. Line terminator is not included in the returned string.
 *
 * The input is decoded using the system default Charset. A [CharacterCodingException] is thrown if input is malformed.
 */
@SinceKotlin("1.6")
public actual fun readln(): String = readlnOrNull() ?: throw ReadAfterEOFException("EOF has already been reached")

/**
 * Reads a line of input from the standard input stream and returns it,
 * or return `null` if EOF has already been reached when [readlnOrNull] is called.
 *
 * LF or CRLF is treated as the line terminator. Line terminator is not included in the returned string.
 *
 * The input is decoded using the system default Charset. A [CharacterCodingException] is thrown if input is malformed.
 */
@SinceKotlin("1.6")
public actual fun readlnOrNull(): String? {
    return wasiReadLineImpl()?.decodeToString()
}
