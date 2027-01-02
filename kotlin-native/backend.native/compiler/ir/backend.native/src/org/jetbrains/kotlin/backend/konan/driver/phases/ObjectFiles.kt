/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.driver.phases

import kotlinx.cinterop.toKString
import llvm.LLVMGetValueName
import llvm.LLVMIsDeclaration
import llvm.LLVMModuleRef
import llvm.LLVMSetValueName
import org.jetbrains.kotlin.backend.common.phaser.createSimpleNamedCompilerPhase
import org.jetbrains.kotlin.backend.konan.BitcodeCompiler
import org.jetbrains.kotlin.backend.konan.driver.NativeBackendPhaseContext
import org.jetbrains.kotlin.backend.konan.driver.utilities.LlvmIrHolder
import org.jetbrains.kotlin.backend.konan.driver.utilities.getDefaultLlvmModuleActions
import org.jetbrains.kotlin.backend.konan.llvm.getFunctions
import org.jetbrains.kotlin.konan.target.Family
import java.nio.file.Path

internal class ObjectFilesInput(
        override val llvmModule: LLVMModuleRef,
        val bitcodeCompiler: BitcodeCompiler,
        val outputPath: Path,
) : LlvmIrHolder

private fun ensureMsvcFunctionsNamed(module: LLVMModuleRef) {
    // LLVM's WinException formats __CxxFrameHandler3 tables and funclet labels
    // ($cppxdata$<name>, $stateUnwindMap$<name>, $ip2state$<name>, ?dtor$N@?0?<name>@4HA)
    // directly from the LLVM function name. Multiple unnamed defined functions in one
    // object file (e.g. private static initializers in release/LTO builds) collide on empty <name>.
    var anonymousIndex = 0
    for (function in getFunctions(module)) {
        if (LLVMIsDeclaration(function) == 0 && LLVMGetValueName(function)?.toKString().isNullOrEmpty()) {
            LLVMSetValueName(function, "__kn_msvc_anon_${anonymousIndex++}")
        }
    }
}

/**
 * The [ObjectFilesPhase] compiles the given LLVM module into an object file.
 *
 * The LLVM IR is dumped and verified *before* the phase, since emitting the object file may modify the module.
 */
internal val ObjectFilesPhase = createSimpleNamedCompilerPhase<NativeBackendPhaseContext, ObjectFilesInput>(
        name = "ObjectFiles",
        preactions = getDefaultLlvmModuleActions(),
) { context, input ->
    if (context.config.target.family == Family.MSVC) {
        ensureMsvcFunctionsNamed(input.llvmModule)
    }
    input.bitcodeCompiler.makeObjectFile(input.llvmModule, input.outputPath)
}
