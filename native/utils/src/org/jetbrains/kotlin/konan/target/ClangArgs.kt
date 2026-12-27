/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import java.io.File

internal object Android {
    const val API = "21"

    /** Names of directories in the NDK. They don't depend on the spelling of the target triple. */
    private class NdkNames(val architecture: String, val triple: String)

    private val ndkNames = mapOf(
            Architecture.X86 to NdkNames("x86", "i686-linux-android"),
            Architecture.X64 to NdkNames("x86_64", "x86_64-linux-android"),
            Architecture.ARM32 to NdkNames("arm", "arm-linux-androideabi"),
            Architecture.ARM64 to NdkNames("arm64", "aarch64-linux-android")
    )

    private fun ndkNames(target: KonanTarget): NdkNames = requireNotNull(ndkNames[target.architecture]) {
        "Unsupported architecture ${target.architecture.name} of the Android target '$target'."
    }

    fun architectureDirForTarget(target: KonanTarget): String = "android-${API}/arch-${ndkNames(target).architecture}"

    fun ndkTriple(target: KonanTarget): String = ndkNames(target).triple
}

sealed class ClangArgs(
        private val configurables: Configurables,
        private val forJni: Boolean,
        private val forCStubs: Boolean = false,
) {

    private val absoluteTargetToolchain: String
        get() = configurables.absoluteTargetToolchain
    private val absoluteTargetSysRoot: String
        get() = configurables.absoluteTargetSysRoot
    private val absoluteLlvmHome = configurables.absoluteLlvmHome
    private val target = configurables.target
    private val targetTriple = configurables.targetTriple

    // TODO: Should be dropped in favor of real MSVC target.
    private val argsForWindowsJni = forJni && target == KonanTarget.MINGW_X64

    @Deprecated("args for building runtime moved to runtime building code")
    val clangArgsSpecificForKonanSources: List<String>
        get() {
            val konanOptions = listOfNotNull(
                    target.architecture.name.takeIf { target != KonanTarget.WATCHOS_ARM64 },
                    "ARM32".takeIf { target == KonanTarget.WATCHOS_ARM64 },
                    target.family.name.takeIf { target.family != Family.MINGW },
                    "WINDOWS".takeIf { target.family == Family.MINGW },
                    "MACOSX".takeIf { target.family == Family.OSX },
                    "APPLE".takeIf { target.family.isAppleFamily },

                    "NO_64BIT_ATOMIC".takeUnless { target.supports64BitAtomics() },
                    "NO_UNALIGNED_ACCESS".takeUnless { target.supportsUnalignedAccess() },
                    "FORBID_BUILTIN_MUL_OVERFLOW".takeUnless { target.supports64BitMulOverflow() },

                    "OBJC_INTEROP".takeIf { target.supportsObjcInterop() },
                    "HAS_FOUNDATION_FRAMEWORK".takeIf { target.hasFoundationFramework() },
                    "HAS_UIKIT_FRAMEWORK".takeIf { target.hasUIKitFramework() },
                    "REPORT_BACKTRACE_TO_IOS_CRASH_LOG".takeIf { target.supportsIosCrashLog() },
                    "SUPPORTS_GRAND_CENTRAL_DISPATCH".takeIf { target.supportsGrandCentralDispatch },
                    "SUPPORTS_SIGNPOSTS".takeIf { target.supportsSignposts },
            ).map { "KONAN_$it=1" }
            val otherOptions = listOfNotNull(
                    "USE_ELF_SYMBOLS=1".takeIf { target.binaryFormat() == BinaryFormat.ELF },
                    "ELFSIZE=${target.pointerBits()}".takeIf { target.binaryFormat() == BinaryFormat.ELF },
                    "MACHSIZE=${target.pointerBits()}".takeIf { target.binaryFormat() == BinaryFormat.MACH_O },
                    "__ANDROID__".takeIf { target.family == Family.ANDROID },
                    "USE_PE_COFF_SYMBOLS=1".takeIf { target.binaryFormat() == BinaryFormat.PE_COFF },
                    "UNICODE".takeIf { target.family == Family.MINGW },
                    "USE_WINAPI_UNWIND=1".takeIf { target.supportsWinAPIUnwind() },
                    "USE_GCC_UNWIND=1".takeIf { target.supportsGccUnwind() }
            )
            return (konanOptions + otherOptions).map { "-D$it" }
        }

    private val binDir: String
        get() = "$absoluteTargetToolchain/bin"
    // TODO: Use buildList
    private val commonClangArgs: List<String> = mutableListOf<List<String>>().apply {
        // Currently, MinGW toolchain contains old LLVM 8, and -fuse-ld=lld picks linker from there.
        // And, unfortunately, `-fuse-ld=<absolute path>` doesn't work correctly for MSVC toolchain.
        // That's why we just don't add $absoluteTargetToolchain/bin to binary search path in case of JNI compilation.
        // TODO: Can be removed after MinGW sysroot update.
        if (!argsForWindowsJni) {
            // The C stubs are only compiled to bitcode, which runs no tools from the toolchain.
            if (!forCStubs) add(listOf("-B$binDir"))
        } else {
            require(configurables is MingwConfigurables)
            add(configurables.msvc.compilerFlags())
            add(configurables.windowsKit.compilerFlags())
            // Do not depend on link.exe from Visual Studio.
            add(listOf("-fuse-ld=lld"))
        }
        add(listOf("-fno-stack-protector"))
        if (configurables is GccConfigurables) {
            add(listOf("--gcc-toolchain=${configurables.absoluteGccToolchain}"))
        }
        val targetString: String = when {
            argsForWindowsJni -> "x86_64-pc-windows-msvc"
            configurables is AppleConfigurables -> {
                targetTriple.copy(
                        os = "${targetTriple.os}${configurables.osVersionMin}"
                ).toString()
            }
            else -> configurables.targetTriple.toString()
        }
        add(listOf("-target", targetString))
        val hasCustomSysroot = configurables is AndroidConfigurables
                || argsForWindowsJni
        if (forCStubs) {
            // The C stubs include no headers. A sysroot that doesn't exist keeps the host out of their compilation:
            // without one, clang takes SDKROOT or /, and it reads SDKSettings.json from an Apple target's sysroot.
            val noSysRoot = "$absoluteLlvmHome/no-sysroot"
            add(if (configurables is AppleConfigurables) listOf("-isysroot", noSysRoot) else listOf("--sysroot=$noSysRoot"))
            add(listOf("-nostdlibinc", "-Wno-missing-sysroot"))
        } else if (!hasCustomSysroot) {
            when (configurables) {
                // isysroot and sysroot on darwin are _almost_ synonyms.
                // The first one parses SDKSettings.json while second one is not.
                is AppleConfigurables -> {
                    add(listOf("-isysroot", absoluteTargetSysRoot))
                    if (targetTriple.isMacabi) {
                        add(
                            listOf(
                                "-L$absoluteTargetSysRoot/System/iOSSupport/usr/lib",
                                "-L$absoluteTargetToolchain/lib/swift/maccatalyst",
                                "-F$absoluteTargetSysRoot/System/iOSSupport/System/Library/Frameworks",
                            )
                        )
                    }
                }
                else -> add(listOf("--sysroot=$absoluteTargetSysRoot"))
            }
        }
        // PIC is not required on Windows (and Clang will fail with `error: unsupported option '-fPIC'`)
        if (configurables !is MingwConfigurables) {
            // `-fPIC` allows us to avoid some problems when producing dynamic library.
            // See KT-43502.
            add(listOf("-fPIC"))
        }
        if (!forJni && !forCStubs) add(configurables.sdkClangArgs())
    }.flatten()

    private val specificClangArgs: List<String> = when {
        target == KonanTarget.LINUX_ARM32_HFP -> listOf(
                "-mfpu=vfp", "-mfloat-abi=hard"
        )

        target.family == Family.ANDROID -> {
            val sysRootArgs = if (forCStubs) emptyList() else {
                val clangTarget = Android.ndkTriple(target)
                val architectureDir = Android.architectureDirForTarget(target)
                val toolchainSysroot = "$absoluteTargetToolchain/sysroot"
                listOf(
                        "--sysroot=$absoluteTargetSysRoot/$architectureDir",
                        "-I$toolchainSysroot/usr/include/c++/v1",
                        "-I$toolchainSysroot/usr/include",
                        "-I$toolchainSysroot/usr/include/$clangTarget"
                )
            }
            listOf("-D__ANDROID_API__=${Android.API}") + sysRootArgs + when (target.architecture) {
                // KT-73559
                Architecture.ARM64 -> listOf("-mno-outline-atomics")
                else -> emptyList()
            }
        }

        else -> emptyList()
    }

    val clangPaths: List<String>
        get() = listOf("$absoluteLlvmHome/bin", binDir)

    /**
     * Clang args for Objectice-C and plain C compilation.
     */
    val clangArgs: Array<String> = (commonClangArgs + specificClangArgs).toTypedArray()

    /**
     * Clang args for C++ compilation.
     */
    val clangXXArgs: Array<String> = clangArgs + when (configurables) {
        is AppleConfigurables -> arrayOf(
                "-stdlib=libc++"
        )
        else -> emptyArray()
    }

    // Kept for compatibility, remove later.
    @Deprecated("args for building runtime moved to runtime building code")
    @Suppress("DEPRECATION")
    val clangArgsForKonanSources =
            clangXXArgs + clangArgsSpecificForKonanSources

    @Deprecated("args for building runtime moved to runtime building code")
    @Suppress("DEPRECATION")
    val clangArgsForKonanCxxSources =
            (clangXXArgs + clangArgsSpecificForKonanSources).asList()

    @Deprecated("args for building runtime moved to runtime building code")
    @Suppress("DEPRECATION")
    val clangArgsForKonanCSources =
            (clangArgs + clangArgsSpecificForKonanSources).asList()

    private val libclangSpecificArgs =
            // libclang works not exactly the same way as the clang binary and
            // (in particular) uses different default header search path.
            // See e.g. http://lists.llvm.org/pipermail/cfe-dev/2013-November/033680.html
            // We workaround the problem with -isystem flag below.
            // TODO: Revise after update to LLVM 10.
            listOf("-isystem", "$absoluteLlvmHome/lib/clang/${configurables.llvmVersion}/include")

    /**
     * libclang args for plain C and Objective-C.
     *
     * Note that it's different from [clangArgs].
     */
    val libclangArgs: List<String> =
            libclangSpecificArgs + clangArgs

    /**
     * libclang args for C++.
     *
     * Note that it's different from [clangXXArgs].
     */
    val libclangXXArgs: List<String> =
            libclangSpecificArgs + clangXXArgs

    private val targetClangCmd
            = listOf("${absoluteLlvmHome}/bin/clang") + clangArgs

    private val targetClangXXCmd
            = listOf("${absoluteLlvmHome}/bin/clang++") + clangXXArgs

    private val targetArCmd
            = listOf("${absoluteLlvmHome}/bin/llvm-ar")


    fun clangC(vararg userArgs: String) = targetClangCmd + userArgs.asList()

    fun clangCXX(vararg userArgs: String) = targetClangXXCmd + userArgs.asList()

    fun llvmAr(vararg userArgs: String) = targetArCmd + userArgs.asList()

    /**
     * Should be used when compiling library for JNI.
     * For example, it is used for Kotlin/Native's Clang and LLVM libraries.
     *
     * Keep in sync with NativePlugin.kt
     */
    class Jni(configurables: Configurables) : ClangArgs(configurables, forJni = true) {
        private val jdkDir by lazy {
            val home = File(System.getProperty("java.home")).canonicalFile
            val parent = home.parentFile
            val javaHome = System.getenv("JAVA_HOME")?.let(::File)

            listOfNotNull(home, parent, javaHome)
                .firstOrNull { it.resolve("include").exists() }?.absolutePath
                ?: error("JNI headers not found")
        }

        val hostCompilerArgsForJni: Array<String> by lazy {
            listOf("", HostManager.jniHostPlatformIncludeDir)
                    .map { "-I$jdkDir/include/$it" }
                    .toTypedArray()
        }
    }

    /**
     * Used for compiling native code that meant to be run on end-user's hardware.
     * E.g., Kotlin/Native runtime and interop stubs.
     */
    class Native(configurables: Configurables) : ClangArgs(configurables, forJni = false)

    /**
     * Used for compiling the C and Objective-C stubs that the compiler generates for interop, with [clangC].
     * They include no headers, so they need neither the target toolchain nor its sysroot,
     * and their compilation depends only on the target, not on the host.
     */
    class CStubs(configurables: Configurables) : ClangArgs(configurables, forJni = false, forCStubs = true)
}
