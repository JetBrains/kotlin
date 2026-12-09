/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.daemon

import org.jetbrains.kotlin.daemon.common.DaemonCallbackChannel
import org.jetbrains.kotlin.daemon.common.LoopbackNetworkInterface
import org.jetbrains.kotlin.daemon.common.SOCKET_ANY_FREE_PORT
import org.jetbrains.kotlin.daemon.common.SerializedDataContainer
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.daemon.common.serialization.MessageVisitor
import org.jetbrains.kotlin.daemon.common.serialization.SerializationFormat
import org.jetbrains.kotlin.daemon.common.serialization.deserialize
import java.rmi.server.UnicastRemoteObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.jvm.java

internal class BtaCallbackChannel(
    val serializer: SerializationFormat,
    val messageVisitors: List<MessageVisitor>,
    port: Int = SOCKET_ANY_FREE_PORT,
) : DaemonCallbackChannel,
    UnicastRemoteObject(port, LoopbackNetworkInterface.clientLoopbackSocketFactory, LoopbackNetworkInterface.serverLoopbackSocketFactory) {

    private val messageVisitorsLookup = ConcurrentHashMap<Class<out Message>, Array<MessageVisitor>>()

    override fun report(message: SerializedDataContainer) {
        report(serializer.deserialize<Message>(message))
    }

    override fun reportBatch(messageList: SerializedDataContainer) {
        serializer.deserialize<List<Message>>(messageList).forEach { report(it) }
    }

    private fun report(message: Message) {
        messageVisitorsLookup[message::class.java]?.let { visitors ->
            visitors.forEach { it.accept(message) }
            return
        }

        messageVisitorsLookup.putIfAbsent(message::class.java, messageVisitors.filter {
            it.accept(message)
        }.toTypedArray())
    }
}
