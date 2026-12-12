/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

/**
 * Describes how a compiler option interacts with the compiler caches. The caches are built by separate compilations spawned
 * by the compiler, and the cache directory is selected by the cache flavor computed from the cache-affecting options.
 */
enum class CachePolicy(val affectsSystemFlavor: Boolean = false, val affectsUserFlavor: Boolean = false) {
    /**
     * Isn't passed to the cache builds: either only matters for the top-level compilation (linking, ObjC export,
     * the runtime globals overridden in the final binary, etc.), or is set up for the cache builds explicitly.
     * Doesn't affect the cache flavors.
     */
    NOT_PROPAGATED,

    /** Is passed to the cache builds, but doesn't affect the cache flavors. */
    PROPAGATED,

    /** The caches can't be used at all when the option is set. */
    INCOMPATIBLE,

    /**
     * Affects the runtime, which is compiled into the stdlib cache. Is passed to the cache builds
     * and is a part of the flavor of the distribution libraries' caches.
     */
    AFFECTS_RUNTIME(affectsSystemFlavor = true, affectsUserFlavor = false),

    /**
     * Affects only the code generated for the user libraries: the distribution libraries don't use the corresponding feature.
     * Is passed to the cache builds, and is a part of the caches' flavor but only of the user libraries, so the distribution
     * libraries' caches (including the ones shipped with the distribution) are still reused.
     */
    AFFECTS_USER_CODEGEN(affectsSystemFlavor = false, affectsUserFlavor = true),

    /**
     * Affects the code generated for any library. Is passed to the cache builds and is a part of all cache flavors.
     * Basically, is both [AFFECTS_RUNTIME] and [AFFECTS_USER_CODEGEN] simultaneously.
     */
    AFFECTS_CODEGEN(affectsSystemFlavor = true, affectsUserFlavor = true);

    val affectsCacheFlavor get() = affectsSystemFlavor || affectsUserFlavor
}
