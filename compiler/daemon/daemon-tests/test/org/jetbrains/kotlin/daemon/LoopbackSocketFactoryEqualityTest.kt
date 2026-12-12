/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.daemon

import org.jetbrains.kotlin.daemon.common.LoopbackNetworkInterface
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotSame

@DisplayName("KT-92698: a deserialized daemon socket factory is equal to the local one")
class LoopbackSocketFactoryEqualityTest {
    // RMI reuses an endpoint, and its "RMI RenewClean" thread, only for a stub whose socket factory equals a known one
    private fun assertEqualAfterSerialization(factory: Any) {
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(factory) } }.toByteArray()
        val deserialized = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }

        assertNotSame(factory, deserialized)
        assertEquals(factory, deserialized)
        assertEquals(factory.hashCode(), deserialized.hashCode())
    }

    @Test
    fun clientSocketFactory() {
        assertEqualAfterSerialization(LoopbackNetworkInterface.clientLoopbackSocketFactory)
    }

    @Test
    fun serverSocketFactory() {
        assertEqualAfterSerialization(LoopbackNetworkInterface.serverLoopbackSocketFactory)
    }
}
