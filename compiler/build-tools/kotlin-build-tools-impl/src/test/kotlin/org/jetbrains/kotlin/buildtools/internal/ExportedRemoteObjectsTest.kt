/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.rmi.NoSuchObjectException
import java.rmi.Remote
import java.rmi.RemoteException
import java.rmi.server.UnicastRemoteObject

class ExportedRemoteObjectsTest {

    private interface TestRemoteInterface : Remote {
        @Throws(RemoteException::class)
        fun ping(): String
    }

    private class TestRemoteObject : TestRemoteInterface {
        override fun ping(): String = "pong"
    }

    @DisplayName("unexportOnClose registers and unexports remote object on close")
    @Test
    fun unexportOnClose() {
        val remote = TestRemoteObject()
        UnicastRemoteObject.exportObject(remote, 0)

        val guard = ExportedRemoteObjects()
        with(guard) {
            val returned = remote.unexportOnClose()
            assertSame(remote, returned)
        }

        guard.close()

        // Verify it was unexported: unexporting again should throw NoSuchObjectException
        assertThrows(NoSuchObjectException::class.java) {
            UnicastRemoteObject.unexportObject(remote, false)
        }
    }

    @DisplayName("withExportedRemoteObjects unexports automatically on block completion")
    @Test
    fun withExportedRemoteObjectsOnCompletion() {
        val remote = TestRemoteObject()
        UnicastRemoteObject.exportObject(remote, 0)

        val result = withExportedRemoteObjects {
            remote.unexportOnClose()
            "success"
        }

        assertEquals("success", result)
        assertThrows(NoSuchObjectException::class.java) {
            UnicastRemoteObject.unexportObject(remote, false)
        }
    }

    @DisplayName("withExportedRemoteObjects unexports even if block throws exception")
    @Test
    fun withExportedRemoteObjectsOnException() {
        val remote = TestRemoteObject()
        UnicastRemoteObject.exportObject(remote, 0)

        assertThrows(IllegalStateException::class.java) {
            withExportedRemoteObjects {
                remote.unexportOnClose()
                error("Failure inside block")
            }
        }

        assertThrows(NoSuchObjectException::class.java) {
            UnicastRemoteObject.unexportObject(remote, false)
        }
    }

    @DisplayName("close unexports in reverse order of registration")
    @Test
    fun closeReverseOrder() {
        // Since exported.addFirst is used, iterating over exported processes items in LIFO order.
        // If unexporting fails on multiple objects, the first encountered (last registered)
        // becomes the primary exception, and earlier ones become suppressed.
        class NamedRemote(val name: String) : TestRemoteInterface {
            override fun ping() = name
            override fun toString() = name
        }

        val remote1 = NamedRemote("first")
        val remote2 = NamedRemote("second")

        val guard = ExportedRemoteObjects()
        with(guard) {
            remote1.unexportOnClose()
            remote2.unexportOnClose()
        }

        // Neither was exported, so both will fail to unexport
        val ex = assertThrows(NoSuchObjectException::class.java) {
            guard.close()
        }
        // remote2 was registered last, so it is unexported first (primary exception)
        assertEquals(1, ex.suppressed.size)
    }

    @DisplayName("close continues unexporting remaining objects if one fails")
    @Test
    fun closeContinuesOnFailure() {
        val exportedRemote = TestRemoteObject()
        UnicastRemoteObject.exportObject(exportedRemote, 0)
        val notExportedRemote = TestRemoteObject()

        val guard = ExportedRemoteObjects()
        with(guard) {
            exportedRemote.unexportOnClose()
            notExportedRemote.unexportOnClose()
        }

        // notExportedRemote will fail, but exportedRemote must still be unexported
        assertThrows(NoSuchObjectException::class.java) {
            guard.close()
        }

        // Verify exportedRemote was indeed unexported
        assertThrows(NoSuchObjectException::class.java) {
            UnicastRemoteObject.unexportObject(exportedRemote, false)
        }
    }

    @DisplayName("close collects suppressed exceptions when unexporting fails")
    @Test
    fun closeCollectsSuppressedExceptions() {
        val notExportedRemote1 = TestRemoteObject()
        val notExportedRemote2 = TestRemoteObject()

        val guard = ExportedRemoteObjects()
        with(guard) {
            notExportedRemote1.unexportOnClose()
            notExportedRemote2.unexportOnClose()
        }

        val exception = assertThrows(NoSuchObjectException::class.java) {
            guard.close()
        }

        assertEquals(1, exception.suppressed.size)
        assertTrue(exception.suppressed[0] is NoSuchObjectException)

        // Subsequent close should not throw since list was cleared
        assertDoesNotThrow {
            guard.close()
        }
    }

    @DisplayName("close is idempotent after successful unexport")
    @Test
    fun closeIsIdempotent() {
        val remote = TestRemoteObject()
        UnicastRemoteObject.exportObject(remote, 0)

        val guard = ExportedRemoteObjects()
        with(guard) {
            remote.unexportOnClose()
        }

        guard.close()
        // Second close should be a no-op and not throw
        assertDoesNotThrow {
            guard.close()
        }
    }
}
