/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.session.FirJavaInterop
import java.io.File
import java.util.ServiceLoader

/**
 * The parts of the CLI pipeline that exist only for the PSI parse tree kind, and the PSI Java view of
 * the frontend that `-Xjava-direct=false` selects.
 */
interface CliPsiSupport {
    fun collectSources(configuration: CompilerConfiguration, projectEnvironment: VfsBasedProjectEnvironment): GroupedKtSources

    fun findSourceFile(projectEnvironment: VfsBasedProjectEnvironment, file: File): KtSourceFile?

    fun buildRawFir(
        session: FirSession,
        files: List<KtSourceFile>,
        diagnosticsCollector: BaseDiagnosticsCollector,
        reportFilesAndLines: ((Int, Int) -> Unit)?,
    ): List<FirFile>

    fun createPsiJavaInterop(projectEnvironment: VfsBasedProjectEnvironment, withJavaSources: Boolean): FirJavaInterop

    companion object {
        val instance: CliPsiSupport by lazy {
            ServiceLoader.load(CliPsiSupport::class.java, CliPsiSupport::class.java.classLoader).firstOrNull()
                ?: error(
                    "The PSI parse tree kind and the PSI Java view (-Xjava-direct=false) require the PSI support " +
                            "of the compiler (module 'cli-psi'), which is not on the classpath"
                )
        }
    }
}
