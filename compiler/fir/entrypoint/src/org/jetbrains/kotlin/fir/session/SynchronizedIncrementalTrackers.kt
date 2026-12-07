/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.session

import org.jetbrains.kotlin.incremental.components.EnumWhenTracker
import org.jetbrains.kotlin.incremental.components.ICFileMappingTracker
import org.jetbrains.kotlin.incremental.components.ImportTracker
import org.jetbrains.kotlin.incremental.components.InlineConstTracker
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.incremental.components.Position
import org.jetbrains.kotlin.incremental.components.ScopeKind
import java.io.File

/*
 * The trackers of the incremental compilation are provided by the build system and are not thread-safe. Some of them send each record
 * to the other process. The parallel frontend reports to them from several threads, so the access to a tracker is serialized.
 *
 * The lock is the tracker itself: the sessions of the different modules of a compilation wrap the same tracker.
 */

internal class SynchronizedLookupTracker(private val delegate: LookupTracker) : LookupTracker {
    override val requiresPosition: Boolean
        get() = delegate.requiresPosition

    override fun record(filePath: String, position: Position, scopeFqName: String, scopeKind: ScopeKind, name: String) {
        synchronized(delegate) { delegate.record(filePath, position, scopeFqName, scopeKind, name) }
    }

    override fun clear() {
        synchronized(delegate) { delegate.clear() }
    }
}

internal class SynchronizedEnumWhenTracker(private val delegate: EnumWhenTracker) : EnumWhenTracker {
    override fun report(whenExpressionFilePath: String, enumClassFqName: String) {
        synchronized(delegate) { delegate.report(whenExpressionFilePath, enumClassFqName) }
    }
}

internal class SynchronizedImportTracker(private val delegate: ImportTracker) : ImportTracker {
    override fun report(filePath: String, importedFqName: String) {
        synchronized(delegate) { delegate.report(filePath, importedFqName) }
    }
}

internal class SynchronizedInlineConstTracker(private val delegate: InlineConstTracker) : InlineConstTracker {
    override fun report(filePath: String, owner: String, name: String, constType: String) {
        synchronized(delegate) { delegate.report(filePath, owner, name, constType) }
    }
}

internal class SynchronizedFileMappingTracker(private val delegate: ICFileMappingTracker) : ICFileMappingTracker {
    override fun recordSourceFilesToOutputFileMapping(sourceFiles: Collection<File>, outputFile: File) {
        synchronized(delegate) { delegate.recordSourceFilesToOutputFileMapping(sourceFiles, outputFile) }
    }

    override fun recordSourceReferencedByCompilerPlugin(sourceFile: File) {
        synchronized(delegate) { delegate.recordSourceReferencedByCompilerPlugin(sourceFile) }
    }

    override fun recordOutputFileGeneratedForPlugin(outputFile: File) {
        synchronized(delegate) { delegate.recordOutputFileGeneratedForPlugin(outputFile) }
    }

    override fun recordSourceFileGeneratedForPlugin(sourceFile: File) {
        synchronized(delegate) { delegate.recordSourceFileGeneratedForPlugin(sourceFile) }
    }
}
