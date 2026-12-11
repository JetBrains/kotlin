/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoot
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithoutSource
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import java.io.File

/**
 * Collects the sources of each root given after [args]'s first element, the name of the [ParseTreeKind] class to use, on its own,
 * the same way [CollectSourcesPathsTest] does. Prints a `<root>\tsource\t<path>` line per collected source, with the path relative
 * to the working directory, and a `<root>\terror\t<diagnostic>` line per reported error. The test runs this in a forked JVM
 * because a test cannot change its own working directory.
 */
object CollectSourcesPathsTestMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val parseTreeKind = Class.forName(args.first()).kotlin.objectInstance as ParseTreeKind
        val workingDirectory = File("").absoluteFile.toPath()
        for (root in args.drop(1)) {
            val diagnosticsCollector = DiagnosticsCollectorImpl()
            val configuration = CompilerConfiguration.create(diagnosticsCollector, parseTreeKind = parseTreeKind).apply {
                addKotlinSourceRoot(root)
            }
            val disposable = Disposer.newDisposable()
            try {
                val environment = JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)
                for (source in collectSources(configuration, environment).allFiles) {
                    println("$root\tsource\t${workingDirectory.relativize(File(checkNotNull(source.path)).toPath())}")
                }
            } finally {
                disposeRootDisposable(disposable)
            }
            for (diagnostic in diagnosticsCollector.diagnostics.filterIsInstance<KtDiagnosticWithoutSource>()) {
                println("$root\terror\t${diagnostic.factory.name}")
            }
        }
    }
}
