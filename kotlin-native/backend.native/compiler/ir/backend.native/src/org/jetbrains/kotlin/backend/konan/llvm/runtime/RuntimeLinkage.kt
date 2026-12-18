/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm.runtime

import llvm.LLVMGetBasicBlockTerminator
import llvm.LLVMGetNamedFunction
import llvm.LLVMGetPersonalityFn
import llvm.LLVMHasPersonalityFn
import llvm.LLVMIsAInvokeInst
import llvm.LLVMModuleCreateWithNameInContext
import llvm.LLVMModuleRef
import llvm.LLVMSetPersonalityFn
import org.jetbrains.kotlin.backend.konan.MandatoryOptimizationPipeline
import org.jetbrains.kotlin.backend.konan.ModuleOptimizationPipeline
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.config.nativeBinaryOptions.RuntimeLinkageStrategy
import org.jetbrains.kotlin.backend.konan.createLTOPipelineConfigForRuntime
import org.jetbrains.kotlin.backend.konan.llvm.BasicLlvmHelpers
import org.jetbrains.kotlin.backend.konan.llvm.getBasicBlocks
import org.jetbrains.kotlin.backend.konan.llvm.getFunctions
import org.jetbrains.kotlin.backend.konan.llvm.getName
import org.jetbrains.kotlin.backend.konan.llvm.isDefinition
import org.jetbrains.kotlin.backend.konan.llvm.llvmLinkModules2
import org.jetbrains.kotlin.backend.konan.llvm.setFunctionAlwaysInline
import org.jetbrains.kotlin.backend.konan.optimizations.handlePerformanceInlineAnnotation
import kotlin.collections.forEach

internal fun linkRuntimeModules(generationState: NativeGenerationState, runtimeNativeLibraries: List<LLVMModuleRef>): List<LLVMModuleRef> {
    if (runtimeNativeLibraries.isEmpty()) {
        return emptyList()
    }

    runtimeNativeLibraries.forEach {
        prepareRuntimeModule(generationState, it)
    }

    if (generationState.config.runtimeLinkageStrategy == RuntimeLinkageStrategy.Raw) {
        return runtimeNativeLibraries
    }

    val runtimeModule = LLVMModuleCreateWithNameInContext("runtime", generationState.llvmContext)!!
    runtimeNativeLibraries.forEach {
        val failed = llvmLinkModules2(generationState, runtimeModule, it)
        if (failed != 0) {
            throw Error("Failed to link ${it.getName()}")
        }
    }
    val config = createLTOPipelineConfigForRuntime(generationState)

    MandatoryOptimizationPipeline(config, generationState.performanceManager, generationState).use {
        it.execute(runtimeModule)
    }
    ModuleOptimizationPipeline(config, generationState.performanceManager, generationState).use {
        it.execute(runtimeModule)
    }

    return listOf(runtimeModule)
}

/**
 * Perform runtime-specific bitcode processing (e.g. lower custom runtime annotations).
 */
private fun prepareRuntimeModule(generationState: NativeGenerationState, module: LLVMModuleRef) {
    if (generationState.config.rustRuntime) {
        removeUnusedRustPersonalities(module)
        // rustc ignores #[inline(always)] on exported symbols. Specialize allocation
        // for the constant size and finalizer flags at each Kotlin allocation site.
        if (generationState.config.inlineForPerformance) {
            for (name in listOf("AllocInstance", "Kotlin_RustHeap_Allocate")) {
                val function = LLVMGetNamedFunction(module, name) ?: continue
                if (function.isDefinition()) setFunctionAlwaysInline(function)
            }
        }
    }
    handlePerformanceInlineAnnotation(generationState.config, BasicLlvmHelpers(generationState, module))
}

// rustc can leave a personality on a function after removing its last landing pad.
// LLVM will then refuse to inline even trivial reference stores into Kotlin or C++
// functions with a different personality. Kotlin exceptions unwind through Rust
// without cleanup. Never remove a personality needed for local exception handling.
private fun removeUnusedRustPersonalities(module: LLVMModuleRef) {
    val personality = LLVMGetNamedFunction(module, "rust_eh_personality") ?: return
    for (function in getFunctions(module)) {
        if (LLVMHasPersonalityFn(function) == 0 || LLVMGetPersonalityFn(function) != personality) continue
        if (getBasicBlocks(function).none { LLVMIsAInvokeInst(LLVMGetBasicBlockTerminator(it)) != null }) {
            LLVMSetPersonalityFn(function, null)
        }
    }
}