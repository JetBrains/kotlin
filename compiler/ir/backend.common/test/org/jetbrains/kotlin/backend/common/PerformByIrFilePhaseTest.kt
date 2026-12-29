/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

import org.jetbrains.kotlin.backend.common.phaser.PerformByIrFilePhase
import org.jetbrains.kotlin.builtins.KotlinBuiltIns
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaserState
import org.jetbrains.kotlin.descriptors.impl.ModuleDescriptorImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrFileImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrModuleFragmentImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrFileSymbolImpl
import org.jetbrains.kotlin.ir.util.NaiveSourceBasedFileEntryImpl
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.progress.CompilationCanceledException
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import org.jetbrains.kotlin.progress.ProgressIndicatorAndCompilationCanceledStatus
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class PerformByIrFilePhaseTest {
    @Test
    fun canceledCompilationStopsTheLowering() {
        val storageManager = LockBasedStorageManager.NO_LOCKS
        val builtIns = object : KotlinBuiltIns(storageManager) {}
        val module = IrModuleFragmentImpl(ModuleDescriptorImpl(Name.special("<test>"), storageManager, builtIns))
        module.files += IrFileImpl(NaiveSourceBasedFileEntryImpl("test.kt"), IrFileSymbolImpl(), FqName.ROOT, module)

        val unusedContext = Proxy.newProxyInstance(
            LoweringContext::class.java.classLoader, arrayOf(LoweringContext::class.java)
        ) { _, method, _ -> error("Unexpected call of ${method.name}") } as LoweringContext

        val cancellation = CompilationCanceledException()
        ProgressIndicatorAndCompilationCanceledStatus.setCompilationCanceledStatus(object : CompilationCanceledStatus {
            override fun checkCanceled() = throw cancellation
        })
        try {
            val thrown = assertFailsWith<CompilationCanceledException> {
                PerformByIrFilePhase<LoweringContext>(emptyList()).invoke(PhaseConfig(), PhaserState(), unusedContext, module)
            }
            assertSame(cancellation, thrown)
        } finally {
            ProgressIndicatorAndCompilationCanceledStatus.setCompilationCanceledStatus(null)
        }
    }
}
