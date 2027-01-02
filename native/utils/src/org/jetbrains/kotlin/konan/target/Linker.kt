/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.konan.target

import org.jetbrains.kotlin.konan.KonanPendingCompilationError
import org.jetbrains.kotlin.konan.TempFiles
import java.lang.ProcessBuilder
import java.lang.ProcessBuilder.Redirect
import org.jetbrains.kotlin.konan.exec.Command
import org.jetbrains.kotlin.konan.file.isUnixStaticLib
import org.jetbrains.kotlin.konan.file.isWindowsStaticLib
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeLines

typealias ObjectFile = String
typealias ExecutableFile = String

enum class LinkerOutputKind {
    DYNAMIC_LIBRARY,
    STATIC_LIBRARY,
    EXECUTABLE
}

// Build a static library / cache with a single llvm-ar invocation, used uniformly for every target. llvm-ar produces
// archives that every target's linker accepts, so it replaces the assortment of host/target-specific GNU `ar` versions
// and the undocumented thin-archive flattening trick they relied on (which doesn't even work with llvm-ar).
// See KT-84037; `llvmAr` is the bundled `<llvmHome>/bin/llvm-ar`, which is present for all hosts.
private fun llvmArStaticLibraryCommands(
    llvmAr: String,
    executable: ExecutableFile,
    objectFiles: List<ObjectFile>,
    libraries: List<String>,
    tempFiles: TempFiles,
): List<Command> {
    val members = objectFiles + libraries
    // Operation + modifiers:
    // q - quick-append (safe here: the output archive is deleted by the caller before these commands run,
    //   so it always starts empty);
    // c - create without a warning;
    // s - write the symbol index (the linker resolves members through it);
    // D - deterministic output (zeroed timestamps/uids);
    // L - flatten any .a input by adding its members instead of the archive itself, since linkers don't recurse into member archives
    //   (the replacement for the GNU-ar thin-archive trick — KT-84035; a no-op for plain object files).
    // Note: 'L' is only valid with the 'q' operation.
    val operation = "qcsDL"
    // Always pass the inputs via a response file. A static binary that bundles a per-file cache pulls in hundreds of
    // archives, which would overflow the Windows command-line length limit (CreateProcess error=206); routing through
    // a response file avoids that unconditionally. `--rsp-quoting=windows` keeps backslashes in Windows paths literal
    // (forward-slash Unix paths are unaffected).
    return listOf(Command(llvmAr).apply {
        +"--rsp-quoting=windows"
        +operation
        +executable
        +responseFileArg(tempFiles, "ar-members", members)
    })
}

// Writes [paths] (one entry per line, quoted by [quote]) into a response file and returns the `@file` argument for it.
// By default, entries are just double-quoted. This suits llvm-ar and clang when invoked with `--rsp-quoting=windows`:
// backslashes are kept literally, and spaces are grouped by the quotes, identically on every host.
// Tools that parse response files with GNU rules need [gnuResponseFileQuoted] instead.
private fun responseFileArg(
    tempFiles: TempFiles,
    responseFilePrefix: String,
    paths: List<String>,
    quote: (String) -> String = { "\"$it\"" },
): String {
    val responseFile = tempFiles.create(responseFilePrefix, ".rsp")
    responseFile.writeLines(paths.map(quote))
    return "@${responseFile.absolutePathString()}"
}

/**
 * Quotes [path] as a response file entry for tools that expand `@file` with GNU rules:
 * libiberty's `buildargv` (GNU ld, gold) and LLVM's GNU tokenizer.
 * These rules treat a backslash as an escape even inside double quotes, so backslashes (present in every Windows path)
 * and double quotes are escaped, while the surrounding quotes keep paths with spaces together. See KT-89637.
 */
internal fun gnuResponseFileQuoted(path: String): String =
    path.replace("\\", "\\\\").replace("\"", "\\\"").let { "\"$it\"" }

/**
 * Passes [this] to the linker of [GccBasedLinker] (ld.lld, GNU ld, or gold) via an `@response` file,
 * which avoids execution errors like "Argument list too long".
 * GNU ld and ld.gold don't support `--rsp-quoting=windows`, so the entries are quoted with [gnuResponseFileQuoted].
 */
internal fun List<String>.asGccSpreadArgument(filePrefixName: String, tempFiles: TempFiles): List<String> {
    if (isEmpty()) return emptyList()
    return listOf(responseFileArg(tempFiles, filePrefixName, this, ::gnuResponseFileQuoted))
}

class LinkerArguments(
    val tempFiles: TempFiles,
    val objectFiles: List<ObjectFile>,
    val executable: ExecutableFile,
    val staticLibraries: List<String>,
    val dynamicLibraries: List<String>,
    val linkerArgs: List<String>,
    val optimize: Boolean,
    val debug: Boolean,
    val kind: LinkerOutputKind,
    val outputDsymBundle: String,
    val sanitizer: SanitizerKind? = null,
    val useLlvmLibtoolDarwin: Boolean = false,
)

// TODO: This is for compatibility with CompileToExecutable.kt. Remove after advancing the bootstrap.
@Suppress("unused", "UNUSED_PARAMETER")
fun LinkerFlags.finalLinkCommands(
    objectFiles: List<ObjectFile>, executable: ExecutableFile,
    libraries: List<String>,
    linkerArgs: List<String>, optimize: Boolean,
    debug: Boolean, kind: LinkerOutputKind,
    outputDsymBundle: String, mimallocEnabled: Boolean,
    sanitizer: SanitizerKind? = null,
): List<Command> = with(this) {
    LinkerArguments(
        TempFiles(),
        objectFiles, executable, staticLibraries = libraries, dynamicLibraries = emptyList(), linkerArgs, optimize, debug, kind, outputDsymBundle,
        sanitizer
    ).finalLinkCommands()
}

// Use "clang -v -save-temps" to write linkCommand() method
// for another implementation of this class.
abstract class LinkerFlags(val configurables: Configurables) {

    open val useCompilerDriverAsLinker: Boolean get() = false // TODO: refactor.

    /**
     * Returns list of commands that produces final linker output.
     */
    abstract fun LinkerArguments.finalLinkCommands(): List<Command>

    /**
     * Returns list of commands that link object files into a single one.
     * Pre-linkage is useful for hiding dependency symbols.
     */
    open fun preLinkCommands(objectFiles: List<ObjectFile>, output: ObjectFile): List<Command> =
            error("Pre-link is unsupported for ${configurables.target}.")

    abstract fun filterStaticLibraries(binaries: List<String>): List<String>

    open fun linkStaticLibraries(binaries: List<String>): List<String> {
        val libraries = filterStaticLibraries(binaries)
        // Let's just pass them as absolute paths.
        return libraries
    }

    open fun provideCompilerRtLibrary(libraryName: String, isDynamic: Boolean = false): String? {
        System.err.println("Can't provide $libraryName.")
        return null
    }
}

class AndroidLinker(targetProperties: AndroidConfigurables)
    : LinkerFlags(targetProperties), AndroidConfigurables by targetProperties {

    private val clangTarget = when (val targetString = targetProperties.targetTriple.toString()) {
        "arm-unknown-linux-androideabi" -> "armv7a-linux-androideabi"
        else -> targetProperties.targetTriple.withoutVendor()
    }
    private val prefix = "$absoluteTargetToolchain/bin/${clangTarget}${Android.API}"
    private val clang = if (HostManager.hostIsWindows) "$prefix-clang.cmd" else "$prefix-clang"
    private val llvmAr = "$absoluteLlvmHome/bin/llvm-ar"

    override val useCompilerDriverAsLinker: Boolean get() = true

    override fun filterStaticLibraries(binaries: List<String>) = binaries.filter { it.isUnixStaticLib }

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        require(sanitizer == null) {
            "Sanitizers are unsupported"
        }
        if (kind == LinkerOutputKind.STATIC_LIBRARY)
            return llvmArStaticLibraryCommands(llvmAr, executable, objectFiles, staticLibraries, tempFiles)

        val dynamic = kind == LinkerOutputKind.DYNAMIC_LIBRARY
        val toolchainSysroot = "${absoluteTargetToolchain}/sysroot"
        val architectureDir = Android.architectureDirForTarget(target)
        val apiSysroot = "$absoluteTargetSysRoot/$architectureDir"
        val clangTarget = targetTriple.withoutVendor()
        val libDirs = listOf(
                "--sysroot=$apiSysroot",
                if (target == KonanTarget.ANDROID_X64) "-L$apiSysroot/usr/lib64" else "-L$apiSysroot/usr/lib",
                "-L$toolchainSysroot/usr/lib/$clangTarget/${Android.API}",
                "-L$toolchainSysroot/usr/lib/$clangTarget")
        return listOf(Command(clang).apply {
            +"-o"
            +executable
            when (kind) {
                LinkerOutputKind.EXECUTABLE -> +listOf("-fPIE", "-pie")
                LinkerOutputKind.DYNAMIC_LIBRARY -> +listOf("-fPIC", "-shared")
                LinkerOutputKind.STATIC_LIBRARY -> {}
            }
            +"-target"
            +clangTarget
            +libDirs
            +objectFiles
            if (optimize) +linkerOptimizationFlags
            if (!debug) +linkerNoDebugFlags
            if (dynamic) +linkerDynamicFlags
            if (dynamic) +"-Wl,-soname,${Path(executable).name}"
            +linkerKonanFlags
            +staticLibraries
            +dynamicLibraries
            +linkerArgs
        })
    }
}

class MacOSBasedLinker(targetProperties: AppleConfigurables)
    : LinkerFlags(targetProperties), AppleConfigurables by targetProperties {

    private val libtool: String
        get() = "$absoluteTargetToolchain/bin/libtool"
    private val llvmLibtoolDarwin = "$absoluteLlvmHome/bin/llvm-libtool-darwin"
    private val linker: String
        get() = "$absoluteTargetToolchain/bin/ld"
    private val strip: String
        get() = "$absoluteTargetToolchain/bin/strip"
    private val dsymutil: String
        get() = "$absoluteTargetToolchain/bin/dsymutil"

    private val compilerRtDir: String? by lazy {
        val dir = Path("$absoluteTargetToolchain/lib/clang/").listDirectoryEntries().firstOrNull()?.absolutePathString()
        if (dir != null) "$dir/lib/darwin/" else null
    }

    override fun provideCompilerRtLibrary(libraryName: String, isDynamic: Boolean): String? {
        val prefix = when (target.family) {
            Family.IOS -> if (targetTriple.isMacabi) "osx" else "ios"
            Family.WATCHOS -> "watchos"
            Family.TVOS -> "tvos"
            Family.OSX -> "osx"
            else -> error("Target $target is unsupported")
        }
        // Separate libclang_rt version for simulator appeared in Xcode 12.
        // We don't support Xcode versions older than 12.5 anymore, so no need to check Xcode version.
        val suffix = if (targetTriple.isSimulator) {
            "sim"
        } else {
            ""
        }

        val dir = compilerRtDir
        val mangledLibraryName = if (libraryName.isEmpty()) "" else "${libraryName}_"
        val extension = if (isDynamic) "_dynamic.dylib" else ".a"

        return if (dir != null) "$dir/libclang_rt.$mangledLibraryName$prefix$suffix$extension" else null
    }

    override fun filterStaticLibraries(binaries: List<String>) = binaries.filter { it.isUnixStaticLib }

    // Note that may break in case of 32-bit Mach-O. See KT-37368.
    override fun preLinkCommands(objectFiles: List<ObjectFile>, output: ObjectFile): List<Command> =
        Command(linker).apply {
            +"-r"
            +listOf("-arch", arch)
            +listOf("-syslibroot", absoluteTargetSysRoot)
            +objectFiles
            +listOf("-o", output)
        }.let(::listOf)

    /**
     * Construct -platform_version ld64 argument which contains info about
     * - SDK
     * - minimal OS version
     * - SDK version
     */
    private fun platformVersionFlags(): List<String> = mutableListOf<String>().apply {
        add("-platform_version")

        val platformName = when (target.family) {
            Family.OSX -> "macos"
            Family.IOS -> if (targetTriple.isMacabi) "mac-catalyst" else "ios"
            Family.TVOS -> "tvos"
            Family.WATCHOS -> "watchos"
            else -> error("Unexpected Apple target family: ${target.family}")
        } + if (targetTriple.isSimulator) "-simulator" else ""
        add(platformName)

        add("$osVersionMin.0")
        add(sdkVersion)
    }.toList()

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        val staticLibrariesArgs = if (staticLibraries.isEmpty())
            staticLibraries
        else tempFiles.create("libraries").let { librariesListFile ->
            librariesListFile.writeLines(staticLibraries)
            listOf("-filelist", librariesListFile.absolutePathString())
        }

        val dynamicLibrariesArgs = if (dynamicLibraries.isEmpty())
            dynamicLibraries
        else tempFiles.create("dynamic").let { dynamicLibrariesListFile ->
            dynamicLibrariesListFile.writeLines(dynamicLibraries)
            listOf("-filelist", dynamicLibrariesListFile.absolutePathString())
        }

        if (kind == LinkerOutputKind.STATIC_LIBRARY) {
            require(sanitizer == null) {
                "Sanitizers are unsupported"
            }
            val tool = if (useLlvmLibtoolDarwin) {
                // KT-89897: Apples libtool writes random garbage bytes into `__.SYMDEF` nametable paddings
                // making archives non-reproducible
                if (!Path(llvmLibtoolDarwin).exists()) {
                    error(
                        "llvm-libtool-darwin is not found in the LLVM distribution: $llvmLibtoolDarwin. " +
                                "The 'dev' LLVM variant is required, pass -Xllvm-variant=dev."
                    )
                }
                llvmLibtoolDarwin
            } else {
                libtool
            }
            return listOf(Command(tool).apply {
                +"-D"
                +"-static"
                +listOf("-o", executable)
                +listOf("-arch_only", arch)
                +objectFiles
                +staticLibrariesArgs
                +dynamicLibrariesArgs
            })
        }
        val dynamic = kind == LinkerOutputKind.DYNAMIC_LIBRARY

        val result = mutableListOf<Command>()

        result += Command(linker).apply {
            +"-demangle"
            +listOf("-dynamic", "-arch", arch)
            +platformVersionFlags()
            +listOf("-syslibroot", absoluteTargetSysRoot, "-o", executable)
            +objectFiles
            if (targetTriple.isMacabi) +listOf(
                "-L$absoluteTargetSysRoot/System/iOSSupport/usr/lib",
                "-L$absoluteTargetToolchain/lib/swift/maccatalyst",
                "-F$absoluteTargetSysRoot/System/iOSSupport/System/Library/Frameworks",
            )
            if (optimize) +linkerOptimizationFlags
            if (!debug) +linkerNoDebugFlags
            if (dynamic) +linkerDynamicFlags
            +linkerKonanFlags
            if (compilerRtLibrary != null) +compilerRtLibrary!!
            +staticLibrariesArgs
            +dynamicLibrariesArgs
            +linkerArgs
            +rpath(dynamic, sanitizer)
            when (sanitizer) {
                null -> {}
                SanitizerKind.ADDRESS -> +provideCompilerRtLibrary("asan", isDynamic=true)!!
                SanitizerKind.THREAD -> +provideCompilerRtLibrary("tsan", isDynamic=true)!!
            }
        }

        // TODO: revise debug information handling.
        if (debug) {
            result += dsymUtilCommand(executable, outputDsymBundle)
            if (optimize) {
                result += Command(strip, *stripFlags.toTypedArray(), executable)
            }
        }

        return result
    }

    private val compilerRtLibrary: String? by lazy {
        provideCompilerRtLibrary("")
    }

    private fun rpath(dynamic: Boolean, sanitizer: SanitizerKind?): List<String> = listOfNotNull(
            when (target.family) {
                Family.OSX -> "@executable_path/../Frameworks"
                Family.IOS,
                Family.WATCHOS,
                Family.TVOS -> "@executable_path/Frameworks"
                else -> error(target)
            },
            "@loader_path/Frameworks".takeIf { dynamic },
            compilerRtDir.takeIf { sanitizer != null }
    ).flatMap { listOf("-rpath", it) }

    fun dsymUtilCommand(executable: ExecutableFile, outputDsymBundle: String) =
            object : Command(dsymutilCommand(executable, outputDsymBundle)) {
                override fun runProcess(): Int =
                        executeCommandWithFilter(command)
            }

    // TODO: consider introducing a better filtering directly in Command.
    private fun executeCommandWithFilter(command: List<String>): Int {
        val builder = ProcessBuilder(command)

        // Inherit main process output streams.
        val isDsymUtil = (command[0] == dsymutil)

        builder.redirectOutput(Redirect.INHERIT)
        builder.redirectInput(Redirect.INHERIT)
        if (!isDsymUtil)
            builder.redirectError(Redirect.INHERIT)

        val process = builder.start()
        if (isDsymUtil) {
            /**
             * llvm-lto has option -alias that lets tool to know which symbol we use instead of _main,
             * llvm-dsym doesn't have such a option, so we ignore annoying warning manually.
             */
            val errorStream = process.errorStream
            val outputStream = BufferedReader(InputStreamReader(errorStream))
            while (true) {
                val line = outputStream.readLine() ?: break
                if (!line.contains("warning: could not find object file symbol for symbol _main"))
                    System.err.println(line)
            }
            outputStream.close()
        }
        val exitCode = process.waitFor()
        return exitCode
    }

    fun dsymutilCommand(executable: ExecutableFile, outputDsymBundle: String): List<String> =
            listOf(dsymutil, executable, "-o", outputDsymBundle)
}

class GccBasedLinker(targetProperties: GccConfigurables)
    : LinkerFlags(targetProperties), GccConfigurables by targetProperties {

    private val llvmAr = "$absoluteLlvmHome/bin/llvm-ar"
    override val libGcc = "$absoluteTargetSysRoot/${super.libGcc}"

    private val specificLibs = abiSpecificLibraries.map { "-L${absoluteTargetSysRoot}/$it" }

    override fun provideCompilerRtLibrary(libraryName: String, isDynamic: Boolean): String? {
        require(!isDynamic) {
            "Dynamic compiler rt librares are unsupported"
        }
        // Flexibility required in upgrade from LLVM-11 to LLVM-16
        val clangdir = Path("$absoluteLlvmHome/lib/clang/").listDirectoryEntries().firstOrNull()?.absolutePathString() ?: return null
        val libdir = Path("$clangdir/lib/").listDirectoryEntries().firstOrNull()?.absolutePathString() ?: return null
        val llvm11lib = Path("$libdir/libclang_rt.$libraryName-x86_64.a")
        return if (llvm11lib.exists()) llvm11lib.absolutePathString() else "$libdir/libclang_rt.$libraryName.a"
    }

    override fun filterStaticLibraries(binaries: List<String>) = binaries.filter { it.isUnixStaticLib }

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        if (kind == LinkerOutputKind.STATIC_LIBRARY) {
            require(sanitizer == null) {
                "Sanitizers are unsupported"
            }
            return llvmArStaticLibraryCommands(llvmAr, executable, objectFiles, staticLibraries, tempFiles)
        }
        val dynamic = kind == LinkerOutputKind.DYNAMIC_LIBRARY
        val crtPrefix = "$absoluteTargetSysRoot/$crtFilesLocation"
        val staticLibrariesArgs = staticLibraries.asGccSpreadArgument("static", tempFiles)
        val dynamicLibrariesArgs = dynamicLibraries.asGccSpreadArgument("dynamic", tempFiles)
        // TODO: Can we extract more to the konan.configurables?
        return listOf(Command(absoluteLinker).apply {
            +"--sysroot=${absoluteTargetSysRoot}"
            +"-export-dynamic"
            +"-z"
            +"relro"
            +"--build-id"
            +"--eh-frame-hdr"
            +"-dynamic-linker"
            +dynamicLinker
            linkerHostSpecificFlags.forEach { +it }
            +"-o"
            +executable
            if (!dynamic) +"$crtPrefix/crt1.o"
            +"$crtPrefix/crti.o"
            +if (dynamic) "$libGcc/crtbeginS.o" else "$libGcc/crtbegin.o"
            +"-L$libGcc"
            +"--hash-style=gnu"
            +specificLibs
            if (optimize) +linkerOptimizationFlags
            if (!debug) +linkerNoDebugFlags
            if (dynamic) +linkerDynamicFlags
            +objectFiles
            when (sanitizer) {
                null -> {}
                SanitizerKind.ADDRESS -> {
                    +"-lrt"
                    +provideCompilerRtLibrary("asan")!!
                    +provideCompilerRtLibrary("asan_cxx")!!
                }
                SanitizerKind.THREAD -> {
                    +"-lrt"
                    +provideCompilerRtLibrary("tsan")!!
                    +provideCompilerRtLibrary("tsan_cxx")!!
                }
            }
            +staticLibrariesArgs
            +dynamicLibrariesArgs
            +linkerArgs
            // See explanation about `-u__llvm_profile_runtime` here:
            // https://github.com/llvm/llvm-project/blob/21e270a479a24738d641e641115bce6af6ed360a/llvm/lib/Transforms/Instrumentation/InstrProfiling.cpp#L930
            +linkerKonanFlags
            +linkerGccFlags
            +if (dynamic) "$libGcc/crtendS.o" else "$libGcc/crtend.o"
            +"$crtPrefix/crtn.o"
        })
    }
}

class MingwLinker(targetProperties: MingwConfigurables)
    : LinkerFlags(targetProperties), MingwConfigurables by targetProperties {

    private val llvmAr = "$absoluteLlvmHome/bin/llvm-ar"
    private val clang = "$absoluteLlvmHome/bin/clang++"

    override val useCompilerDriverAsLinker: Boolean get() = true

    override fun filterStaticLibraries(binaries: List<String>) = binaries.filter { it.isWindowsStaticLib || it.isUnixStaticLib }

    override fun provideCompilerRtLibrary(libraryName: String, isDynamic: Boolean): String? {
        require(!isDynamic) {
            "Dynamic compiler rt librares are unsupported"
        }
        val targetSuffix = when (val definedTarget = target) {
            KonanTarget.MINGW_X64 -> "x86_64"
            else -> error("$definedTarget is not supported.")
        }
        val dir = Path("$absoluteLlvmHome/lib/clang/").listDirectoryEntries().firstOrNull()?.absolutePathString()
        return if (dir != null) "$dir/lib/windows/libclang_rt.$libraryName-$targetSuffix.a" else null
    }

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        require(sanitizer == null) {
            "Sanitizers are unsupported"
        }
        if (kind == LinkerOutputKind.STATIC_LIBRARY)
            return llvmArStaticLibraryCommands(llvmAr, executable, objectFiles, staticLibraries, tempFiles)

        val dynamic = kind == LinkerOutputKind.DYNAMIC_LIBRARY

        // A per-file cache (e.g. the one for the stdlib) may contribute hundreds of static libraries. Passing them all
        // directly on the command line overflows the Windows command-line length limit, making CreateProcess fail with
        // error=206 ("The filename or extension is too long"). So pass them via a clang response file (@file), which
        // clang reads itself instead of through CreateProcess. The paths are simply double-quoted and clang is told
        // `--rsp-quoting=windows` (below), so backslashes in Windows paths are kept literally — the same quoting the
        // llvm-ar response file uses. Forward-slash Unix paths from cross-compilation are unaffected.
        fun List<String>.asLinkerInputs(responseFilePrefix: String): List<String> =
            if (isEmpty()) this else listOf(responseFileArg(tempFiles, responseFilePrefix, this))

        val librariesArgs = (staticLibraries + dynamicLibraries).asLinkerInputs("libs")
        val usesResponseFile = librariesArgs.isNotEmpty()

        fun Command.constructLinkerArguments(
                additionalArguments: List<String> = listOf(),
                skipDefaultArguments: List<String> = listOf()
        ): Command = apply {
            // Must precede the @response-file arguments so clang applies this quoting when expanding them.
            if (usesResponseFile) +"--rsp-quoting=windows"
            +listOf("--sysroot", absoluteTargetSysRoot)
            +listOf("-target", targetTriple.toString())
            +listOf("-o", executable)
            +objectFiles
            if (optimize) {
                +linkerOptimizationFlags
            }
            if (!debug) +linkerNoDebugFlags
            if (dynamic) +linkerDynamicFlags
            +librariesArgs
            +linkerArgs
            +linkerKonanFlags.filterNot { it in skipDefaultArguments }
            +additionalArguments
        }

        return listOf(Command(clang).constructLinkerArguments(additionalArguments = listOf("-fuse-ld=$absoluteLinker")))
    }
}

class MsvcLinker(targetProperties: MsvcConfigurables)
    : LinkerFlags(targetProperties), MsvcConfigurables by targetProperties {

    private val llvmAr = "$absoluteLlvmHome/bin/llvm-ar"

    override val useCompilerDriverAsLinker: Boolean get() = false

    override fun filterStaticLibraries(binaries: List<String>) = binaries.filter { it.isWindowsStaticLib || it.isUnixStaticLib }

    override fun provideCompilerRtLibrary(libraryName: String, isDynamic: Boolean): String? {
        require(!isDynamic) {
            "Dynamic compiler runtime libraries are unsupported on MSVC"
        }
        val targetSuffix = when (val definedTarget = target) {
            KonanTarget.MSVC_X64 -> "x86_64"
            else -> error("$definedTarget is not supported.")
        }
        val dir = Path("$absoluteLlvmHome/lib/clang/").listDirectoryEntries().firstOrNull()?.absolutePathString()
        return if (dir != null) "$dir/lib/windows/clang_rt.$libraryName-$targetSuffix.lib" else null
    }

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        require(sanitizer == null) {
            "Sanitizers are unsupported"
        }
        if (kind == LinkerOutputKind.STATIC_LIBRARY)
            return llvmArStaticLibraryCommands(llvmAr, executable, objectFiles, staticLibraries, tempFiles)

        val dynamic = kind == LinkerOutputKind.DYNAMIC_LIBRARY

        val libraries = staticLibraries + dynamicLibraries
        val exeSuffix = if (HostManager.hostIsWindows) ".exe" else ""
        val command = if (hostTargetString("linker") == null && !Path(absoluteLinker).exists()) {
            val lld = Path("$absoluteLlvmHome/bin/lld$exeSuffix")
            if (lld.exists()) {
                Command(lld.absolutePathString()).apply {
                    +"-flavor"
                    +"link"
                }
            } else {
                Command(absoluteLinker)
            }
        } else {
            Command(absoluteLinker)
        }
        return listOf(command.apply {
            +"/nologo"
            +"/out:$executable"
            if (debug) +"/debug"
            if (optimize) +linkerOptimizationFlags
            if (!debug) +linkerNoDebugFlags
            if (dynamic) +linkerDynamicFlags
            +msvc.linkerFlags()
            +windowsKit.linkerFlags()
            if (objectFiles.isNotEmpty()) +responseFileArg(tempFiles, "objs", objectFiles)
            if (libraries.isNotEmpty()) +responseFileArg(tempFiles, "libs", libraries)
            +msvcLinkerArguments(linkerArgs)
            +linkerKonanFlags
        })
    }
}

private class InvalidMsvcLinkerArgument(override val message: String) :
        IllegalArgumentException(message), KonanPendingCompilationError

// Native lld-link flags that begin with `-l` without a colon and must not be mistaken for `-l<lib>`.
private val lldLinkDashLFlags = setOf(
    "-largeaddressaware",
    "-lib",
    "-lldignoreenv",
    "-lldmap",
    "-lldmingw",
    "-ltcg",
)

// Kotlin libraries and cinterop .def files can carry Clang-style linker options.
// Keep native lld-link switches and paths intact, including drive letters and spaces.
internal fun msvcLinkerArguments(arguments: List<String>): List<String> = buildList {
    val raw = arguments.flatMap { if (it.startsWith("-Wl,")) it.removePrefix("-Wl,").split(',') else listOf(it) }.iterator()
    val flattened = buildList {
        while (raw.hasNext()) {
            val arg = raw.next()
            if (arg == "-Xlinker") {
                if (raw.hasNext()) {
                    val unwrapped = raw.next()
                    if (unwrapped.isNotBlank()) {
                        add(unwrapped)
                        continue
                    }
                }
                throw InvalidMsvcLinkerArgument("Missing argument after -Xlinker for the MSVC linker")
            }
            add(arg)
        }
    }
    val args = flattened.iterator()
    fun value(option: String): String {
        if (args.hasNext()) args.next().takeIf { it.isNotBlank() }?.let { return it }
        throw InvalidMsvcLinkerArgument("Missing argument after $option for the MSVC linker")
    }
    fun library(name: String): String = when {
        name == ":" -> throw InvalidMsvcLinkerArgument("Missing file name after -l: for the MSVC linker")
        name.startsWith(":") -> name.drop(1)
        name.endsWith(".lib", ignoreCase = true) -> name
        else -> "$name.lib"
    }
    while (args.hasNext()) {
        val arg = args.next()
        when {
            // lld-link also accepts a dash in place of a slash, case-insensitively.
            arg.lowercase() in lldLinkDashLFlags ||
                    arg.startsWith("-libpath:", ignoreCase = true) || arg.startsWith("-ltcg:", ignoreCase = true) -> add(arg)
            arg == "-L" -> add("/libpath:${value(arg)}")
            arg.startsWith("-L") -> add("/libpath:${arg.drop(2)}")
            arg == "-l" -> add(library(value(arg)))
            arg.startsWith("-l") && (arg.startsWith("-l:") || ':' !in arg) -> add(library(arg.drop(2)))
            // COFF resolves both static and import libraries by file name.
            arg == "-Bstatic" || arg == "-Bdynamic" -> Unit
            else -> add(arg)
        }
    }
}

fun linker(configurables: Configurables): LinkerFlags =
        when (configurables) {
            is GccConfigurables -> GccBasedLinker(configurables)
            is AppleConfigurables -> MacOSBasedLinker(configurables)
            is AndroidConfigurables-> AndroidLinker(configurables)
            is MingwConfigurables -> MingwLinker(configurables)
            is MsvcConfigurables -> MsvcLinker(configurables)
            else -> error("Unexpected target: ${configurables.target}")
        }
