/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.modules

import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleFinder
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class JavaModuleGraphTest {
    @Test
    fun testConcurrentModuleLookupWithLockingStorageManager() {
        val finderCalls = AtomicInteger()
        val finderEntered = CountDownLatch(1)
        val releaseFinder = CountDownLatch(1)
        val finder = JavaModuleFinder { moduleName ->
            finderCalls.incrementAndGet()
            finderEntered.countDown()
            check(releaseFinder.await(10, TimeUnit.SECONDS))
            JavaModule.Automatic(moduleName, emptyList())
        }
        val graph = JavaModuleGraph(finder, LockBasedStorageManager("JavaModuleGraphTest"))
        val executor = Executors.newFixedThreadPool(2)

        try {
            val first = executor.submit<Boolean> { graph.reads("source", "dependency") }
            assertTrue(finderEntered.await(10, TimeUnit.SECONDS))
            val second = executor.submit<Boolean> { graph.reads("source", "dependency") }
            releaseFinder.countDown()

            assertTrue(first.get(10, TimeUnit.SECONDS))
            assertTrue(second.get(10, TimeUnit.SECONDS))
            assertEquals(1, finderCalls.get())
        } finally {
            releaseFinder.countDown()
            executor.shutdownNow()
        }
    }
}
