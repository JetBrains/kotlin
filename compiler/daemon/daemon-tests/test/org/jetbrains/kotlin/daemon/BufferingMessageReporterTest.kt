/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.daemon

import org.jetbrains.kotlin.daemon.common.DaemonCallbackChannel
import org.jetbrains.kotlin.daemon.common.DummyProfiler
import org.jetbrains.kotlin.daemon.common.SerializedDataContainer
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.daemon.common.serialization.SerializationFormat
import org.jetbrains.kotlin.daemon.common.serialization.deserialize
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.rmi.RemoteException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.reflect.KType

class BufferingMessageReporterTest {

    private val serializationFormat = object : SerializationFormat {
        override fun <T> serialize(klass: KType, data: T): SerializedDataContainer {
            val dataToSave = when (data) {
                is List<*> -> data.toList() // make a copy of the list
                else -> data
            }
            return Container(dataToSave)
        }

        override fun <T> deserialize(klass: KType, data: SerializedDataContainer): T {
            @Suppress("UNCHECKED_CAST")
            return (data as Container).any as T
        }

        inner class Container(val any: Any?) : SerializedDataContainer
    }

    private class TestDaemonCallbackChannel(
        private val serializationFormat: SerializationFormat,
        private val onBatch: ((List<Message>) -> Unit)? = null
    ) : DaemonCallbackChannel {
        val receivedBatches = CopyOnWriteArrayList<List<Message>>()

        override fun report(message: SerializedDataContainer) {
            throw UnsupportedOperationException("Only reportBatch is expected")
        }

        override fun reportBatch(messageList: SerializedDataContainer) {
            val messages = serializationFormat.deserialize<List<Message>>(messageList)
            receivedBatches.add(messages)
            onBatch?.invoke(messages)
        }
    }

    private fun createMessage(name: String, value: Long = 1L): Message {
        return Message.Logger.LogLine(
            level = Message.Logger.LogLine.LogLevel.INFO,
            logLine = "$name: $value",
        )
    }

    @DisplayName("single message is reported and flushed on close")
    @Test
    fun singleMessageReportedAndFlushedOnClose() {
        val callbackChannel = TestDaemonCallbackChannel(serializationFormat)
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            val msg = createMessage("metric-1")
            reporter.report(msg)
            reporter.close()

            val allReceived = callbackChannel.receivedBatches.flatten()
            assertEquals(listOf(msg), allReceived)
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("multiple messages are batched together and preserve order")
    @Test
    fun multipleMessagesBatchedTogether() {
        val callbackChannel = TestDaemonCallbackChannel(serializationFormat)
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            val messages = (1..50).map { createMessage("metric-$it", it.toLong()) }
            for (msg in messages) {
                reporter.report(msg)
            }
            reporter.close()

            val allReceived = callbackChannel.receivedBatches.flatten()
            assertEquals(messages, allReceived)
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("messages exceeding buffer size are all delivered")
    @Test
    fun messagesExceedingBufferSizeDelivered() {
        val callbackChannel = TestDaemonCallbackChannel(serializationFormat)
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            // Buffer size is 128, test with 300 messages
            val count = 300
            val messages = (1..count).map { createMessage("msg-$it", it.toLong()) }
            for (msg in messages) {
                reporter.report(msg)
            }
            reporter.close()

            val allReceived = callbackChannel.receivedBatches.flatten()
            assertEquals(count, allReceived.size)
            assertEquals(messages, allReceived)
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("close on empty reporter does not report any batches")
    @Test
    fun closeOnEmptyReporterDoesNotReport() {
        val callbackChannel = TestDaemonCallbackChannel(serializationFormat)
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            reporter.close()

            assertTrue(callbackChannel.receivedBatches.isEmpty())
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("close is idempotent")
    @Test
    fun closeIsIdempotent() {
        val callbackChannel = TestDaemonCallbackChannel(serializationFormat)
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            val msg = createMessage("metric-1")
            reporter.report(msg)
            reporter.close()
            assertDoesNotThrow {
                reporter.close()
            }

            val allReceived = callbackChannel.receivedBatches.flatten()
            assertEquals(listOf(msg), allReceived)
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("exception in reportBatch is rethrown on close")
    @Test
    fun exceptionInReportBatchRethrownOnClose() {
        val expectedException = RemoteException("Connection dropped")
        val callbackChannel = TestDaemonCallbackChannel(
            serializationFormat = serializationFormat,
            onBatch = { throw expectedException }
        )
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            reporter.report(createMessage("metric-fail"))

            val thrown = assertThrows(ExecutionException::class.java) {
                reporter.close()
            }
            assertSame(expectedException, thrown.cause)
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("exception in reportBatch is rethrown on subsequent report")
    @Test
    fun exceptionInReportBatchRethrownOnReport() {
        val expectedException = RemoteException("Remote failure")
        val latch = CountDownLatch(1)
        val callbackChannel = TestDaemonCallbackChannel(
            serializationFormat = serializationFormat,
            onBatch = {
                latch.countDown()
                throw expectedException
            }
        )
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            reporter.report(createMessage("first"))
            assertTrue(latch.await(5, TimeUnit.SECONDS))

            // Wait briefly for the consumer thread to terminate and set isActive = false
            Thread.sleep(100)

            val thrown = assertThrows(ExecutionException::class.java) {
                reporter.report(createMessage("second"))
            }
            assertSame(expectedException, thrown.cause)
        } finally {
            executor.shutdownNow()
        }
    }

    @DisplayName("producer does not hang if consumer fails with full queue")
    @Test
    fun producerDoesNotHangOnConsumerFailure() {
        val latch = CountDownLatch(1)
        val callbackChannel = TestDaemonCallbackChannel(
            serializationFormat = serializationFormat,
            onBatch = {
                latch.await()
                throw RemoteException("Consumer failed")
            }
        )
        val executor = Executors.newCachedThreadPool()
        try {
            val reporter = BufferingMessageReporter(
                callbackChannel = callbackChannel,
                serializationFormat = serializationFormat,
                rpcProfiler = DummyProfiler(),
                executor = executor,
            )

            // Fill queue
            val producer = Executors.newSingleThreadExecutor()
            try {
                val future = producer.submit {
                    for (i in 1..200) {
                        reporter.report(createMessage("msg-$i"))
                    }
                }
                // Release consumer to fail
                latch.countDown()

                // Producer should finish (with exception) rather than hang
                assertThrows(ExecutionException::class.java) {
                    future.get(10, TimeUnit.SECONDS)
                }
            } finally {
                producer.shutdownNow()
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
