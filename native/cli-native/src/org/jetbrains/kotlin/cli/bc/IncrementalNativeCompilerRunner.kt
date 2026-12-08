/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.bc

import org.jetbrains.kotlin.build.report.BuildReporter
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.plugins.PluginsLoader
import org.jetbrains.kotlin.incremental.*
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.incremental.components.LookupTracker.DO_NOTHING
import org.jetbrains.kotlin.incremental.multiproject.ModulesApiHistory
import java.io.File

class IncrementalNativeCompilerRunner(
    workingDir: File,
    reporter: BuildReporter<BuildTimeMetric, BuildPerformanceMetric>,
    buildHistoryFile: File?,
    modulesApiHistory: ModulesApiHistory,
    icFeatures: IncrementalCompilationFeatures = IncrementalCompilationFeatures.DEFAULT_CONFIGURATION,
    pluginsLoader: PluginsLoader? = null,
    lookupTrackerDelegate: LookupTracker = DO_NOTHING,
) : IncrementalKlibCompilerRunner<K2NativeCompilerArguments>(
    workingDir,
    "caches-native",
    reporter,
    buildHistoryFile,
    modulesApiHistory,
    icFeatures,
    pluginsLoader,
    lookupTrackerDelegate,
) {
    override fun calculateSourcesToCompile(
        caches: IncrementalKlibCachesManager,
        changedFiles: ChangedFiles.DeterminableFiles.Known,
        args: K2NativeCompilerArguments,
        messageCollector: MessageCollector,
    ): CompilationMode {
        // TODO KT-92480 Move this check into NativeKlibCompilationOperationImpl.shouldCompileIncrementally
        if (!args.headerKlibPath.isNullOrEmpty()) return CompilationMode.Rebuild(KLIB_HEADER_MODE_IS_NOT_SUPPORTED)
        return super.calculateSourcesToCompile(caches, changedFiles, args, messageCollector)
    }

    override fun createCacheManager(
        icContext: IncrementalCompilationContext, args: K2NativeCompilerArguments
    ): IncrementalKlibCachesManager {
        return IncrementalKlibCachesManager(icContext, cacheDirectory, Native)
    }

    override fun getCompiler(args: K2NativeCompilerArguments): K2Native {
        return K2Native()
    }

    override fun destinationDir(args: K2NativeCompilerArguments): File {
        return File(args.outputName!!)
    }

    override fun classpathForLibrarySetSnapshot(args: K2NativeCompilerArguments): List<File> =
        args.libraries.map { File(it) }

}
