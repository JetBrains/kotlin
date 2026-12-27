/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test

import org.jetbrains.kotlin.konan.exec.Command
import org.jetbrains.kotlin.konan.target.GccConfigurables
import org.jetbrains.kotlin.konan.target.LinkerArguments
import org.jetbrains.kotlin.konan.target.LinkerFlags
import org.jetbrains.kotlin.konan.target.LinkerOutputKind
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.konan.target.NativeSdkExtension
import org.jetbrains.kotlin.konan.target.Platform
import org.jetbrains.kotlin.konan.target.id

class TestSdk : NativeSdkExtension() {
    override fun createLinker(sdk: NativeCustomSdk, platform: Platform): LinkerFlags {
        check(sdk.target.family.id == "test-os" && sdk.targetTriple.architecture == "x86_64")
        return TestLinker(platform.configurables as GccConfigurables)
    }
}

/** Links with the Clang driver, unlike the default linker for Linux. */
private class TestLinker(private val tools: GccConfigurables) : LinkerFlags(tools) {
    override val useCompilerDriverAsLinker: Boolean get() = true

    override fun filterStaticLibraries(binaries: List<String>) = binaries.filter { it.endsWith(".a") }

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        if (kind == LinkerOutputKind.STATIC_LIBRARY) return llvmArCommands()
        return listOf(Command("${tools.absoluteLlvmHome}/bin/clang++").apply {
            +"--target=${tools.targetTriple}"
            +"--sysroot=${tools.absoluteTargetSysRoot}"
            +"--gcc-install-dir=${tools.absoluteTargetSysRoot}/${tools.libGcc}"
            +"-fuse-ld=lld"
            +(if (kind == LinkerOutputKind.DYNAMIC_LIBRARY) "-shared" else "-no-pie")
            +"-o"
            +executable
            +gnuResponseFileArgs("inputs", objectFiles + staticLibraries + dynamicLibraries)
            +linkerArgs
            +"-pthread"
            +"-ldl"
        })
    }
}
