/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

import org.jetbrains.kotlin.builtins.KotlinBuiltIns
import org.jetbrains.kotlin.descriptors.impl.ModuleDescriptorImpl
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.impl.IrFileImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrModuleFragmentImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrFileSymbolImpl
import org.jetbrains.kotlin.ir.util.NaiveSourceBasedFileEntryImpl
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class BackendExceptionTest {
    private class ExceptionWithContext : BackendExceptionWithContext("with context", null)

    private fun lowerFileThrowing(exception: Throwable) {
        val storageManager = LockBasedStorageManager.NO_LOCKS
        val builtIns = object : KotlinBuiltIns(storageManager) {}
        val module = IrModuleFragmentImpl(ModuleDescriptorImpl(Name.special("<test>"), storageManager, builtIns))
        module.files += IrFileImpl(NaiveSourceBasedFileEntryImpl("test.kt"), IrFileSymbolImpl(), FqName.ROOT, module)

        val pass = object : FileLoweringPass {
            override fun lower(irFile: IrFile) = throw exception
        }
        pass.lower(module)
    }

    @Test
    fun reportRethrowsExceptionWithContext() {
        val exception = ExceptionWithContext()
        val thrown = assertFailsWith<ExceptionWithContext> { BackendException.report(exception, "test phase", "test.kt") }
        assertSame(exception, thrown)
    }

    @Test
    fun reportWrapsOtherExceptions() {
        val exception = IllegalArgumentException("no context")
        val thrown = assertFailsWith<BackendException> { BackendException.report(exception, "test phase", "test.kt") }
        assertSame(exception, thrown.cause)
    }

    @Test
    fun fileLoweringRethrowsExceptionWithContext() {
        val exception = ExceptionWithContext()
        val thrown = assertFailsWith<ExceptionWithContext> { lowerFileThrowing(exception) }
        assertSame(exception, thrown)
    }

    @Test
    fun fileLoweringWrapsOtherExceptions() {
        val exception = IllegalArgumentException("no context")
        val thrown = assertFailsWith<CompilationException> { lowerFileThrowing(exception) }
        assertSame(exception, thrown.cause)
    }
}
