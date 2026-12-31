/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.psi

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.isFile
import com.intellij.psi.PsiManager
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.KtVirtualFileSourceFile
import org.jetbrains.kotlin.cli.common.CliPsiSupport
import org.jetbrains.kotlin.cli.common.GroupedKtSources
import org.jetbrains.kotlin.cli.common.additionalSourceFilesInput
import org.jetbrains.kotlin.cli.common.applyFirProcessSourcesExtension
import org.jetbrains.kotlin.cli.common.collectSourceFiles
import org.jetbrains.kotlin.cli.common.messages.PsiSyntaxErrorReporter
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.countLinesOfCode
import org.jetbrains.kotlin.cli.jvm.compiler.findFileByPath
import org.jetbrains.kotlin.cli.jvm.compiler.psiJavaInterop
import org.jetbrains.kotlin.cli.pipeline.jvm.asKtFilesList
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.pipeline.buildFirFromKtFiles
import org.jetbrains.kotlin.fir.session.FirJavaInterop
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.psi.KtFile
import java.io.File

class CliPsiSupportImpl : CliPsiSupport {
    override fun collectSources(configuration: CompilerConfiguration, projectEnvironment: VfsBasedProjectEnvironment): GroupedKtSources {
        // PSI files are created by file type, so the PSI parse kind needs the file types registered by the plugins
        var pluginsConfigured = false
        fun ensurePluginsConfigured() {
            if (!pluginsConfigured) {
                @OptIn(K1Deprecation::class)
                for (extension in configuration.getCompilerExtensions(CompilerConfigurationExtension)) {
                    extension.updateFileRegistry(projectEnvironment.project)
                }
                pluginsConfigured = true
            }
        }

        return configuration.collectSourceFiles(
            findFile = projectEnvironment::findVirtualFile,
            extension = { it.extension },
            isFile = { it.isFile },
            path = { it.path },
            isKotlinFile = {
                ensurePluginsConfigured()
                it.fileType == KotlinFileType.INSTANCE
            },
            createSourceFile = ::KtVirtualFileSourceFile,
            applyExtensions = {
                applyFirProcessSourcesExtension(configuration, { projectEnvironment.additionalSourceFilesInput(configuration) }, it)
            },
        ).toPsiSources(projectEnvironment.project)
    }

    override fun findSourceFile(projectEnvironment: VfsBasedProjectEnvironment, file: File): KtSourceFile? =
        projectEnvironment.findVirtualFile(file)?.let(::KtVirtualFileSourceFile)

    override fun buildRawFir(
        session: FirSession,
        files: List<KtSourceFile>,
        diagnosticsCollector: BaseDiagnosticsCollector,
        reportFilesAndLines: ((Int, Int) -> Unit)?,
    ): List<FirFile> {
        val ktFiles = files.asKtFilesList()
        ktFiles.forEach { PsiSyntaxErrorReporter.reportSyntaxErrors(it, diagnosticsCollector) }
        reportFilesAndLines?.invoke(ktFiles.size, ktFiles.countLinesOfCode())
        return session.buildFirFromKtFiles(ktFiles)
    }

    override fun createPsiJavaInterop(
        projectEnvironment: VfsBasedProjectEnvironment,
        withJavaSources: Boolean,
    ): FirJavaInterop = projectEnvironment.psiJavaInterop(withJavaSources)
}

private fun VfsBasedProjectEnvironment.findVirtualFile(file: File): VirtualFile? =
    findFileByPath(file.absoluteFile.normalize().path)

private fun GroupedKtSources.toPsiSources(project: Project): GroupedKtSources {
    val psiManager = PsiManager.getInstance(project)
    val sourceToKtFile = HashMap<KtSourceFile, KtPsiSourceFile?>()

    fun Collection<KtSourceFile>.mapToPsiSourceFiles(): Set<KtPsiSourceFile> {
        return mapNotNullTo(LinkedHashSet()) l@{ source ->
            sourceToKtFile.getOrPut(source) {
                check(source is KtVirtualFileSourceFile) { "Unexpected source file ${source::class.simpleName}: ${source.path}" }
                val ktFile = psiManager.findFile(source.virtualFile) as? KtFile ?: return@l null
                KtPsiSourceFile(ktFile)
            }
        }
    }

    return GroupedKtSources(
        platformSources = platformSources.mapToPsiSourceFiles(),
        commonSources = commonSources.mapToPsiSourceFiles(),
        sourcesByModuleName = sourcesByModuleName.mapValues { it.value.mapToPsiSourceFiles() },
    )
}
