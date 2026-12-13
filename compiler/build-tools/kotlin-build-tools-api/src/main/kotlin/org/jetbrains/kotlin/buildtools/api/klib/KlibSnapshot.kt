/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.klib

import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import java.nio.file.Path

/**
 * A snapshot of a klib used for detecting changes in incremental compilation.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface KlibSnapshot {
    /**
     * Snapshots of the files in the klib.
     */
    public val klibFileSnapshots: List<KlibFileSnapshot>

    /**
     * Saves the snapshot to [path].
     */
    public fun saveSnapshot(path: Path)
}

/**
 * A snapshot of one file in a klib.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface KlibFileSnapshot {
    /**
     * The fully qualified name of the package the file belongs to.
     */
    public val packageName: String

    /**
     * A hash of the file's content.
     */
    public val contentHash: Long
}
