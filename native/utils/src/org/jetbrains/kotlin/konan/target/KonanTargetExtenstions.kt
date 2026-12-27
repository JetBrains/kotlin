/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

/** Whether the Kotlin/Native distribution supports the target itself. */
val KonanTarget.isPredefined: Boolean get() = KonanTarget.predefinedTargets[name] == this

/** The name that `kotlin.native.Platform.familyId` returns. */
val Family.id: String
    get() = when (this) {
        Family.OSX -> "macosx"
        Family.MINGW -> "windows"
        else -> visibleName
    }

fun KonanTarget.binaryFormat() = family.binaryFormat

@Suppress("DEPRECATION") // watchos_arm64 is the only target with smaller pointers than its architecture has.
fun KonanTarget.pointerBits() = if (this == KonanTarget.WATCHOS_ARM64) 32 else architecture.bitness

fun KonanTarget.supportsLibBacktrace(): Boolean = binaryFormat() != BinaryFormat.PE_COFF

// TODO: Add explicit WATCHOS_DEVICE_ARM64 after compiler update.
fun KonanTarget.supportsCoreSymbolication(): Boolean =
        this in listOf(
                KonanTarget.MACOS_X64, KonanTarget.MACOS_ARM64, KonanTarget.IOS_X64,
                KonanTarget.IOS_SIMULATOR_ARM64, KonanTarget.TVOS_X64, KonanTarget.TVOS_SIMULATOR_ARM64,
                KonanTarget.WATCHOS_X64, KonanTarget.WATCHOS_SIMULATOR_ARM64
        )

fun KonanTarget.supportsGccUnwind(): Boolean = binaryFormat() == BinaryFormat.ELF
// MINGW_X64 target does not support GCC unwind, since its sysroot contains libgcc version < 12 having misfeature, see KT-49240
fun KonanTarget.supportsWinAPIUnwind(): Boolean = binaryFormat() == BinaryFormat.PE_COFF

fun KonanTarget.supportsObjcInterop(): Boolean = family.isAppleFamily
fun KonanTarget.hasFoundationFramework(): Boolean = family.isAppleFamily
fun KonanTarget.hasUIKitFramework(): Boolean = family == Family.IOS || family == Family.TVOS
fun KonanTarget.supports64BitMulOverflow(): Boolean = pointerBits() == 64 || family.isAppleFamily

// TODO: Add explicit WATCHOS_DEVICE_ARM64 after compiler update.
fun KonanTarget.supportsIosCrashLog(): Boolean = when (this) {
    KonanTarget.IOS_ARM64 -> true
    KonanTarget.WATCHOS_ARM64 -> true
    KonanTarget.TVOS_ARM64 -> true
    else -> false
}

/*
 * While not 100% correct here, using atomic ops on iOS armv7 requires 8 byte alignment,
 * and general ABI requires 4-byte alignment on 64-bit long fields as mentioned in
 * https://developer.apple.com/library/archive/documentation/Xcode/Conceptual/iPhoneOSABIReference/Articles/ARMv6FunctionCallingConventions.html#//apple_ref/doc/uid/TP40009021-SW1
 * See https://github.com/ktorio/ktor/issues/941 for the context.
 */
fun KonanTarget.supports64BitAtomics(): Boolean = pointerBits() == 64 || architecture == Architecture.X86

/** Unaligned access is an optimization, so an architecture that isn't known to support it does without. */
fun KonanTarget.supportsUnalignedAccess(): Boolean = when (architecture) {
    Architecture.X86, Architecture.X64 -> true
    Architecture.ARM64 -> this != KonanTarget.WATCHOS_ARM64
    else -> false
}

/** The runtime can reserve address space and return parts of it to the OS. */
fun KonanTarget.supportsMmap(): Boolean = binaryFormat() != BinaryFormat.PE_COFF

fun KonanTarget.supportsStackProtector(): Boolean = binaryFormat() != BinaryFormat.PE_COFF

/** Without this support, only the standard library can have a cache. */
fun KonanTarget.supportsLibraryCaches(): Boolean = binaryFormat() != BinaryFormat.PE_COFF

/** Whether the parallel mark GC marks on a single thread by default. */
fun KonanTarget.prefersSingleThreadedMark(): Boolean = binaryFormat() == BinaryFormat.PE_COFF

/** A program can be a dynamic library that Android loads as a `NativeActivity`. */
fun KonanTarget.supportsNativeActivity(): Boolean = family == Family.ANDROID

fun KonanTarget.needSmallBinary() = when {
    family == Family.WATCHOS -> true
    family.isAppleFamily -> architecture == Architecture.ARM32
    else -> false
}

fun KonanTarget.supportedSanitizers(): List<SanitizerKind> =
    when(this) {
        is KonanTarget.LINUX_X64 -> listOf(SanitizerKind.ADDRESS, SanitizerKind.THREAD)
        is KonanTarget.MACOS_X64 -> listOf(SanitizerKind.THREAD)
        is KonanTarget.MACOS_ARM64 -> listOf(SanitizerKind.THREAD)
        // TODO: Enable ASAN on macOS. Currently there's an incompatibility between clang frontend version and clang_rt.asan version.
        // TODO: Consider supporting mingw.
        else -> listOf()
    }

val KonanTarget.supportsGrandCentralDispatch
    get() = family.isAppleFamily

val KonanTarget.supportsSignposts
    get() = family.isAppleFamily
