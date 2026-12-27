/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import java.io.File
import java.io.Serializable

/**
 * A target that isn't a part of the Kotlin/Native distribution.
 *
 * [properties] are options of `konan.properties` without the name of the target. Only `targetTriple` is required. The object
 * file format, the architecture and the common compiler flags follow from it. The default sysroot is `files/sysroot`
 * in [root]. A value can refer to other options of `konan.properties`, for example `$toolchainDependency.linux_x64`,
 * and to files in [root] with `@SDK@`.
 *
 * @param family the OS name for `kotlin.native.Platform.familyId`. By default, it follows from the triple.
 * @param root the directory with the files of the target, including its `runtime` and `platformLibs`.
 */
class TargetDescription(
    val name: String,
    family: String?,
    val properties: Map<String, String>,
    val root: File,
    klibTarget: String = name,
) : Serializable {
    init {
        require(name.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]*"))) { "Invalid target name '$name'." }
        require(name !in HostManager.reservedNames && name != NativeCustomSdk.PORTABLE_TARGET) {
            "'$name' is a name of Kotlin/Native. Choose another name for the target."
        }
        require(family == null || family.matches(Regex("[a-z][a-z0-9._-]*"))) { "Invalid OS family '$family' of the target '$name'." }
        for (key in properties.keys) {
            require(key in targetProperties || key in hostTargetProperties) {
                "Unknown property '$key' of the target '$name'. Supported properties: " +
                        (targetProperties + hostTargetProperties).sorted().joinToString() + "."
            }
        }
    }

    val targetTriple: TargetTriple =
        requireNotNull(properties["targetTriple"]) { "Missing 'targetTriple' of the target '$name'." }.let { triple ->
            try {
                TargetTriple.fromString(triple)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Invalid 'targetTriple' of the target '$name'. ${e.message}", e)
            }
        }

    val target: KonanTarget = KonanTarget(name, targetTriple.family(family), targetTriple.architecture(), klibTarget)

    init {
        require(target.binaryFormat() != BinaryFormat.MACH_O) {
            "The target '$name' uses '$targetTriple'. External targets for Apple platforms aren't supported."
        }
        require(!targetTriple.environment.orEmpty().matches(Regex(".*(x32|n32|ilp32)"))) {
            "The target '$name' uses '$targetTriple'. 32-bit pointers on a 64-bit architecture aren't supported."
        }
        require((target.family == Family.ANDROID) == targetTriple.isAndroid) {
            "The family of the target '$name' doesn't match '$targetTriple'. The family 'android' and Android triples only work together."
        }
        require(target.family != Family.ANDROID || targetTriple.environment.orEmpty().none { it.isDigit() }) {
            "Remove the version from '$targetTriple' of the target '$name'. Kotlin/Native uses the Android API ${Android.API}."
        }
    }

    /** The options for [Distribution.properties], including the defaults. */
    internal fun konanProperties(): Map<String, String> {
        val host = HostManager.host
        fun key(property: String) = "$property." + if (property in hostTargetProperties) hostTargetSuffix(host, target) else name

        return buildMap {
            for ((property, value) in defaultProperties + properties) put(key(property), value)
            put("sdkRoot.$name", root.absolutePath)
        }
    }

    /** The options that [properties] doesn't need to repeat. */
    val defaultProperties: Map<String, String> get() = buildMap {
        put("targetCpu", if (target.architecture == Architecture.X64) "x86-64" else "generic")
        put("clangFlags", "-cc1 -emit-obj -disable-llvm-optzns -x ir -ffunction-sections -fdata-sections")
        put("clangNooptFlags", "-O1")
        put("clangOptFlags", "-O3")
        put("clangDebugFlags", "-O0")
        put("llvmInstructionSelector", "default")
        if (target.binaryFormat() == BinaryFormat.ELF) {
            put("dynamicLibraryRelocationMode", "pic")
            put("staticLibraryRelocationMode", "pic")
            if (target.family == Family.ANDROID) {
                // The Clang driver links binaries for Android.
                put("linkerNoDebugFlags", "-Wl,-S")
                put("executableRelocationMode", "pic")
            } else {
                put("linkerNoDebugFlags", "-S")
                put("linkerDynamicFlags", "-shared")
                put("linkerOptimizationFlags", "--gc-sections")
            }
        }
        // Without a sysroot, Clang would use the headers of the host.
        put("targetSysRoot", "@SDK@/files/sysroot")
        // The bundled LLVM can compile and link for any target.
        val llvm = "\$llvmHome.${HostManager.hostName}"
        put("targetToolchain", llvm)
        put("gccToolchain", llvm)
        put("linker", "$llvm/bin/ld.lld")
    }

    override fun equals(other: Any?): Boolean =
        other is TargetDescription && other.target == target && other.properties == properties && other.root == root

    override fun hashCode(): Int = 31 * target.hashCode() + properties.hashCode()

    override fun toString(): String = name

    companion object {
        /** The options of `konan.properties` that a description can set. */
        val targetProperties: Set<String> = setOf(
            "targetTriple", "targetCpu", "targetCpuFeatures", "targetSysRoot", "gccToolchain", "libGcc", "clangDriverFlags",
            "dynamicLinker", "abiSpecificLibraries", "crtFilesLocation", "linkerGccFlags", "linkerKonanFlags",
            "linkerOptimizationFlags", "linkerNoDebugFlags", "linkerDynamicFlags", "clangFlags", "clangNooptFlags",
            "clangOptFlags", "clangDebugFlags", "llvmInstructionSelector", "llvmInlineThreshold",
            "dynamicLibraryRelocationMode", "staticLibraryRelocationMode", "executableRelocationMode",
        )

        /** Like [targetProperties], but the values depend on the host as well. */
        val hostTargetProperties: Set<String> = setOf("targetToolchain", "linker", "linkerHostSpecificFlags", "dependencies")
    }
}

private val TargetTriple.isAndroid: Boolean get() = environment?.startsWith("android") == true

private fun TargetTriple.binaryFormat(): BinaryFormat = when {
    os.matches(Regex("(windows|cygwin|uefi).*")) -> BinaryFormat.PE_COFF
    vendor == "apple" || os.matches(Regex("(darwin|macos|ios|tvos|watchos|xros|driverkit).*")) -> BinaryFormat.MACH_O
    architecture.startsWith("wasm") -> throw IllegalArgumentException("Kotlin/Native can't compile for '$this'. Use Kotlin/Wasm.")
    else -> BinaryFormat.ELF
}

private fun TargetTriple.family(id: String?): Family {
    val name = id ?: when {
        os.startsWith("windows") && environment?.startsWith("gnu") == true -> Family.MINGW.name
        isAndroid -> Family.ANDROID.name
        // The OS can contain a version, like in 'freebsd14.0'.
        else -> os.takeWhile { it.isLetter() }.ifEmpty { "unknown" }
    }
    val format = binaryFormat()
    return Family.entries.find { it.name == name.uppercase() && it.binaryFormat == format } ?: Family(name.uppercase(), format)
}

private fun TargetTriple.architecture(): Architecture = when {
    architecture == "x86_64" || architecture == "amd64" -> Architecture.X64
    architecture.matches(Regex("i[3-9]86")) -> Architecture.X86
    architecture == "aarch64" || architecture == "arm64" -> Architecture.ARM64
    architecture.matches(Regex("(arm|thumb)(v.*)?")) -> Architecture.ARM32
    else -> Architecture(architecture.uppercase(), if ("64" in architecture || architecture == "s390x") 64 else 32)
}

/** Extra arguments for compiling C and C++ sources for a [TargetDescription]. */
internal fun Configurables.sdkClangArgs(): List<String> {
    if (targetString("sdkRoot") == null) return emptyList()
    return buildList {
        if (this@sdkClangArgs is GccConfigurables) {
            // ClangArgs always sets --gcc-toolchain. Clang doesn't use it for systems like OpenHarmony.
            add("-Wno-unused-command-line-argument")
            val libGcc = targetString("libGcc")
            if (absoluteGccToolchain != absoluteLlvmHome && libGcc != null) {
                // Clang looks for a GCC installation by the target triple, which can differ from the one of the toolchain.
                // The path to libgcc is '<...>/lib/gcc/<triple>/<version>'.
                add("--gcc-triple=${File(libGcc).parentFile.name}")
            }
        }
        addAll(targetList("clangDriverFlags"))
    }
}
