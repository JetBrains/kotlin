/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.library

import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.library.BaseKotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.loader.KlibPlatformChecker
import org.jetbrains.kotlin.library.nativeTargets

/**
 * Accepts libraries for a [target] that the distribution doesn't support itself. The stdlib works with any target.
 * A library built for a predefined target doesn't, even if both targets have the same platform.
 *
 * @param metadata Whether the compilation produces metadata. It can use metadata of any source set, which has no targets.
 */
class SdkKlibPlatformChecker(target: KonanTarget, metadata: Boolean = false) : KlibPlatformChecker {
    private val native = KlibPlatformChecker.Native()
    private val exact =
        if (metadata) KlibPlatformChecker.NativeMetadata(target.klibTarget) else KlibPlatformChecker.Native(target.klibTarget)

    override fun check(library: BaseKotlinLibrary) =
        if (library.isNativeStdlib || NativeCustomSdk.PORTABLE_TARGET in library.nativeTargets) native.check(library)
        else exact.check(library)
}
