/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.SharedNpmProjectDuplicateWorkspace.WorkspaceOwner
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProject
import org.jetbrains.kotlin.gradle.targets.js.npm.PackageJson
import org.jetbrains.kotlin.gradle.targets.js.npm.fixSemver
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import java.io.File

/**
 * Assembles the shared-npm-project for one platform from the collected npm dependency reports:
 * one workspace `package.json` per compilation plus the root `package.json` listing all workspaces.
 */
@CacheableTask
abstract class KotlinSetupSharedNpmProjectTask internal constructor() : DefaultTask(), UsesKotlinToolingDiagnostics {

    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val reportFiles: ConfigurableFileCollection

    /** The path of the project that produced each file in [reportFiles]. */
    @get:Internal // only used in diagnostic messages
    internal abstract val reportProjectPaths: MapProperty<File, String>

    @get:Internal // only used in diagnostic messages
    internal abstract val platform: Property<KotlinWebPlatformType>

    @get:Input
    abstract val rootPackageName: Property<String>

    @get:Input
    abstract val rootPackageVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /** The directory of the shared npm project that contains a workspace per compilation. */
    private val packagesDirectory: File
        get() = outputDirectory.get().asFile.resolve("packages")

    @TaskAction
    protected fun assemble() {
        val outputDirectory = outputDirectory.get().asFile
        packagesDirectory.deleteRecursively()

        val reports = validNpmDependencyReports(reportFiles.files.sorted())
            ?: return

        val workspaceVersion = fixSemver(rootPackageVersion.get())
        val workspaceNames = reports.values
            .map { report ->
                val name = report.compilation
                report.toPackageJson(workspaceVersion).saveTo(packagesDirectory.resolve(name).resolve(NpmProject.PACKAGE_JSON))
                name
            }
            .sorted()

        PackageJson(rootPackageName.get(), workspaceVersion).apply {
            private = true
            workspaces = workspaceNames.map { "${packagesDirectory.name}/$it" }
        }.saveTo(outputDirectory.resolve(NpmProject.PACKAGE_JSON))
    }

    /**
     * The npm dependency reports in [files], or `null` if a diagnostic was reported because they are not valid.
     */
    private fun validNpmDependencyReports(files: List<File>): Map<File, NpmDependencyReport>? {
        val reports = files.associateWith { file -> file.npmDependencyReportOrNull() }
        val invalidFiles = reports.filterValues { it == null }.keys.toList()
        if (invalidFiles.isNotEmpty()) {
            reportDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectInvalidNpmDependencyReport(invalidFiles))
            return null
        }
        val validReports = reports.mapValues { (_, report) -> checkNotNull(report) }

        val projectPaths = reportProjectPaths.get()
        val duplicateWorkspaces = validReports.entries
            .groupBy(
                keySelector = { (_, report) ->
                    // Ignore case: some OSes have case-insensitive file systems
                    report.compilation.lowercase()
                },
                valueTransform = { (file, report) ->
                    WorkspaceOwner(
                        projectPath = projectPaths[file] ?: file.path,
                        workspaceName = report.compilation,
                    )
                },
            )
            .filterValues { owners -> owners.size > 1 }
            .mapValues { (_, owners) -> owners.sortedBy { it.projectPath } }
            .toSortedMap()
        if (duplicateWorkspaces.isNotEmpty()) {
            reportDiagnostic(
                KotlinToolingDiagnostics.SharedNpmProjectDuplicateWorkspace(platform.get(), duplicateWorkspaces)
            )
            return null
        }

        return validReports
    }

    private fun File.npmDependencyReportOrNull(): NpmDependencyReport? =
        runCatching { readNpmDependencyReport(this) }.getOrNull()?.takeIf { it.compilation.isNotBlank() }
}

private fun NpmDependencyReport.toPackageJson(version: String) = PackageJson(compilation, version).also {
    it.dependencies.putAll(dependencies)
    it.devDependencies.putAll(devDependencies)
    it.peerDependencies.putAll(peerDependencies)
    it.optionalDependencies.putAll(optionalDependencies)
}
