/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.library.KotlinLibrary
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.readLines

/**
 * The libraries which are not built along with the binary being linked (e.g. were downloaded from a repository).
 * They are cached once in the auto-cache directory and, unlike the user's libraries, are not a subject of the incremental compilation.
 *
 * A library is external if any of the following holds:
 * - it is one of [artifacts], i.e. the build system has explicitly told so;
 * - it resides in one of [roots]. This is merely a guess (an external library might reside anywhere, see KT-92850),
 *   but it is the only source of information when the build system hasn't provided the artifacts, or has provided only some of them.
 */
internal class ExternalLibraries(roots: Collection<Path>, artifacts: Collection<Path>) {
    private val roots = roots.mapNotNull { it.toRealPathOrNull() }
    private val artifacts = artifacts.mapNotNullTo(mutableSetOf()) { it.toRealPathOrNull() }

    operator fun contains(library: KotlinLibrary): Boolean =
            library.canonicalPath in artifacts || roots.any { library.canonicalPath.startsWith(it) }

    companion object {
        /**
         * Extracts the paths of the artifacts from the file with the graph of external dependencies (`-Xexternal-dependencies`).
         *
         * The format (see `org.jetbrains.kotlin.gradle.tasks.ResolvedDependenciesSupport`): an unindented line describes a module,
         * and each of the indented lines following it is the absolute path of an artifact of that module.
         */
        fun readArtifacts(externalDependenciesFile: Path): List<Path> = externalDependenciesFile.readLines()
                .filter { it.isNotBlank() && it.first().isWhitespace() }
                .map { Path(it.trimStart()) }

        private fun Path.toRealPathOrNull(): Path? = takeIf { it.exists() }?.toRealPath()
    }
}
