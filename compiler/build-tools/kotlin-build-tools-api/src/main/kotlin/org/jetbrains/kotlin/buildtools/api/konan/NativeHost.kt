/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.konan

import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget

/**
 * A host that the Kotlin/Native compiler can run on, and the targets it supports there.
 *
 * What a host can do differs by target: for example, any host compiles klibs for [KonanTarget.IOS_ARM64], but only macOS builds binaries for it.
 *
 * If a later compiler version adds a target that this version of the API has no [KonanTarget] entry for, the target is left out of the sets.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * Obtain instances of this interface from [NativePlatformToolchain.supportedHosts].
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface NativeHost {
    /**
     * The target whose binaries run directly on this host, e.g. [KonanTarget.MACOS_ARM64] for an Apple Silicon Mac.
     */
    public val target: KonanTarget

    /**
     * The targets this host can compile Kotlin sources to klibs for.
     */
    public val klibTargets: Set<KonanTarget>

    /**
     * The targets this host can run cinterop for.
     */
    public val cinteropTargets: Set<KonanTarget>

    /**
     * The targets this host can build binaries for: executables, frameworks, and static or shared libraries.
     */
    public val binaryTargets: Set<KonanTarget>
}
