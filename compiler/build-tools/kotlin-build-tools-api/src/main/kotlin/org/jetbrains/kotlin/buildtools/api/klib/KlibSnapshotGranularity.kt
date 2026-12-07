/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.klib

import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi

/**
 * The granularity of a klib snapshot.
 *
 * There are currently two granularity levels:
 *   - [FILE_LEVEL] (coarse-grained): The size of the snapshot will be smaller, but we will have coarse-grained klib changes, which
 *     means more source files will be recompiled.
 *   - [FILE_MEMBER_LEVEL] (fine-grained): The size of the snapshot will be larger, but we will have fine-grained klib changes, which
 *     means fewer source files will be recompiled.
 *
 * Therefore, [FILE_LEVEL] is typically suitable for klibs that are infrequently changed (e.g., external libraries), whereas
 * [FILE_MEMBER_LEVEL] is suitable for klibs that are frequently changed (e.g., klibs produced by the current project).
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public enum class KlibSnapshotGranularity {

    /**
     * Snapshotting level that allows tracking whether a file in a klib has changed without tracking what specific declarations
     * in the file (e.g., classes, functions or properties) have changed.
     */
    FILE_LEVEL,

    /**
     * Snapshotting level that allows tracking not only whether a file in a klib has changed but also what specific declarations
     * in the file (e.g., classes, functions or properties, including members of classes) have changed.
     */
    FILE_MEMBER_LEVEL,
}
