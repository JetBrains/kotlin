/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileTree
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProject
import org.jetbrains.kotlin.gradle.targets.js.npm.PackageJson
import org.jetbrains.kotlin.gradle.targets.js.npm.fixSemver
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.SHARED_NPM_PACKAGES_DIRECTORY
import java.io.File

/**
 * Assembles the shared-npm-project for one platform from the collected npm dependency reports:
 * one workspace `package.json` per compilation plus the root `package.json` listing all workspaces.
 *
 * [KotlinInstallNpmDependenciesTask] installs the npm dependencies into the same directory.
 */
@DisableCachingByDefault(because = "Only writes package.json files")
abstract class KotlinSetupSharedNpmProjectTask internal constructor() : DefaultTask(), UsesKotlinToolingDiagnostics {

    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val reportFiles: ConfigurableFileCollection

    @get:Input
    abstract val rootPackageName: Property<String>

    @get:Input
    abstract val rootPackageVersion: Property<String>

    /**
     * Versions of npm packages that replace the versions requested anywhere in the dependency tree, by package name.
     *
     * Written to the `overrides` field of the root `package.json`, which is left out when there are none.
     */
    @get:Input
    internal abstract val overrides: MapProperty<String, String>

    /**
     * Not tracked as a whole: npm installs the dependencies into it, see [packageJsonFiles].
     */
    @get:Internal
    abstract val sharedNpmProjectDirectory: DirectoryProperty

    /**
     * The root `package.json` and the `package.json` of each workspace.
     *
     * Other part of shared npm project: `node_modules`, `package-lock.json` and `kotlin/` files
     * are ignored, as they are written by other tasks.
     */
    @get:OutputFiles
    internal val packageJsonFiles: FileTree
        get() = sharedNpmProjectDirectory.sharedNpmProjectPackageJsonFiles()

    @TaskAction
    protected fun assemble() {
        val reports = reportFiles.files.associateWith { file -> file.npmDependencyReportOrNull() }
        val invalidFiles = reports.filterValues { it == null }.keys.sorted()
        if (invalidFiles.isNotEmpty()) {
            reportDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectInvalidNpmDependencyReport(invalidFiles))
            return
        }

        val outputDirectory = sharedNpmProjectDirectory.get().asFile
        val packagesDirectory = outputDirectory.resolve(SHARED_NPM_PACKAGES_DIRECTORY)

        val workspaceVersion = fixSemver(rootPackageVersion.get())
        val workspaceNames = reports.values.filterNotNull()
            .map { report ->
                val name = report.compilation
                report.toPackageJson(workspaceVersion).saveTo(packagesDirectory.resolve(name).resolve(NpmProject.PACKAGE_JSON))
                name
            }
            .sorted()

        // Remove unused workspaces with their content dependencies.
        packagesDirectory.listFiles()?.filter { it.name !in workspaceNames }?.forEach { it.deleteRecursively() }

        val overrideVersions = overrides.get().toSortedMap()
        PackageJson(rootPackageName.get(), rootPackageVersion.get()).apply {
            private = true
            workspaces = workspaceNames.map { "$SHARED_NPM_PACKAGES_DIRECTORY/$it" }
            overrides = overrideVersions.takeIf { it.isNotEmpty() }
        }.saveTo(outputDirectory.resolve(NpmProject.PACKAGE_JSON))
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

/** All package.json files of the shared npm project in this directory, see [KotlinSetupSharedNpmProjectTask.packageJsonFiles]. */
internal fun DirectoryProperty.sharedNpmProjectPackageJsonFiles(): FileTree =
    asFileTree.matching { it.include(NpmProject.PACKAGE_JSON, "$SHARED_NPM_PACKAGES_DIRECTORY/*/${NpmProject.PACKAGE_JSON}") }
