/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.registerCompilerPluginExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PluginRegistrationOwnershipTest {
    private val trace = mutableListOf<String>()

    private inner class TracingRegistrar(private val name: String, private val fail: Boolean = false) : CompilerPluginRegistrar() {
        override val pluginId: String get() = name
        override val supportsK2: Boolean get() = true

        override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
            trace += "register $name"
            registerDisposable { trace += "dispose $name" }
            if (fail) error("$name failed")
        }
    }

    private inner class NumberingRegistrar : CompilerPluginRegistrar() {
        private var registered = 0
        override val pluginId: String get() = "numbering"
        override val supportsK2: Boolean get() = true

        override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
            val number = ++registered
            trace += "register $number"
            registerDisposable { trace += "dispose $number" }
        }
    }

    private fun configuration(vararg registrars: CompilerPluginRegistrar): CompilerConfiguration =
        CompilerConfiguration.create().apply {
            for (registrar in registrars) add(CompilerPluginRegistrar.COMPILER_PLUGIN_REGISTRARS, registrar)
        }

    @Test
    fun failedRegistrationFailsAgainWithoutRunningRegistrars() {
        val configuration = configuration(TracingRegistrar("a"), TracingRegistrar("b", fail = true), TracingRegistrar("c"))
        val parent = Disposer.newDisposable()
        try {
            val failure = assertThrows<IllegalStateException> { configuration.registerCompilerPluginExtensions(parent) }
            assertEquals("b failed", failure.message)
            val retryFailure = assertThrows<IllegalStateException> { configuration.copy().registerCompilerPluginExtensions(parent) }
            assertEquals("The compiler plugin registration failed", retryFailure.message)
        } finally {
            Disposer.dispose(parent)
        }
        assertEquals(listOf("register a", "register b", "dispose b", "dispose a"), trace)
    }

    @Test
    fun copiesSharingTheStorageRegisterOnce() {
        val configuration = configuration(TracingRegistrar("a"))
        val copy = configuration.copy()
        val firstParent = Disposer.newDisposable()
        val secondParent = Disposer.newDisposable()
        val storage = configuration.registerCompilerPluginExtensions(firstParent)
        assertSame(storage, copy.registerCompilerPluginExtensions(secondParent))
        Disposer.dispose(secondParent)
        assertEquals(listOf("register a"), trace)
        Disposer.dispose(firstParent)
        assertEquals(listOf("register a", "dispose a"), trace)
    }

    @Test
    fun freshStoragesRegisterSeparately() {
        val registrar = TracingRegistrar("a")
        val firstParent = Disposer.newDisposable()
        val secondParent = Disposer.newDisposable()
        configuration(registrar).registerCompilerPluginExtensions(firstParent)
        configuration(registrar).registerCompilerPluginExtensions(secondParent)
        Disposer.dispose(firstParent)
        Disposer.dispose(secondParent)
        assertEquals(listOf("register a", "register a", "dispose a", "dispose a"), trace)
    }

    @Test
    fun copiesSharingADirectlyAssignedStorageRegisterOnce() {
        val configuration = configuration(NumberingRegistrar()).apply {
            extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
        }
        val copy = configuration.copy()
        val firstParent = Disposer.newDisposable()
        val secondParent = Disposer.newDisposable()
        configuration.registerCompilerPluginExtensions(firstParent)
        copy.registerCompilerPluginExtensions(secondParent)
        Disposer.dispose(firstParent)
        assertEquals(listOf("register 1", "dispose 1"), trace)
        Disposer.dispose(secondParent)
        assertEquals(listOf("register 1", "dispose 1"), trace)
    }

    @Test
    fun independentConfigurationsSharingAFactoryStorageRegisterOnce() {
        val first = configuration(NumberingRegistrar())
        val second = CompilerConfiguration.create()
        second.extensionsStorage = first.extensionsStorage!!
        val firstParent = Disposer.newDisposable()
        val secondParent = Disposer.newDisposable()
        val storage = first.registerCompilerPluginExtensions(firstParent)
        assertSame(storage, second.registerCompilerPluginExtensions(secondParent))
        Disposer.dispose(firstParent)
        assertEquals(listOf("register 1", "dispose 1"), trace)
        Disposer.dispose(secondParent)
        assertEquals(listOf("register 1", "dispose 1"), trace)
    }

    @Test
    fun failedRegistrationOfAFactoryStorageFailsIndependentConfigurationsSharingIt() {
        val first = configuration(TracingRegistrar("a", fail = true))
        val second = configuration(TracingRegistrar("b"))
        second.extensionsStorage = first.extensionsStorage!!
        val parent = Disposer.newDisposable()
        try {
            val failure = assertThrows<IllegalStateException> { first.registerCompilerPluginExtensions(parent) }
            assertEquals("a failed", failure.message)
            val retryFailure = assertThrows<IllegalStateException> { second.registerCompilerPluginExtensions(parent) }
            assertEquals("The compiler plugin registration failed", retryFailure.message)
        } finally {
            Disposer.dispose(parent)
        }
        assertEquals(listOf("register a", "dispose a"), trace)
    }

    @Test
    fun failedRegistrationOfADirectlyAssignedStorageFailsCopiesWithoutRerunningRegistrars() {
        val configuration = configuration(TracingRegistrar("a", fail = true)).apply {
            extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
        }
        val copy = configuration.copy()
        val parent = Disposer.newDisposable()
        try {
            val failure = assertThrows<IllegalStateException> { configuration.registerCompilerPluginExtensions(parent) }
            assertEquals("a failed", failure.message)
            val retryFailure = assertThrows<IllegalStateException> { copy.registerCompilerPluginExtensions(parent) }
            assertEquals("The compiler plugin registration failed", retryFailure.message)
        } finally {
            Disposer.dispose(parent)
        }
        assertEquals(listOf("register a", "dispose a"), trace)
    }
}
