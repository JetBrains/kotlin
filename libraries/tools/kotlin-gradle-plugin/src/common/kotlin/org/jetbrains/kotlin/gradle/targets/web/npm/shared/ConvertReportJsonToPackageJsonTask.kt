/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.targets.js.npm.PublicPackageJsonTask.Companion.removeFileDependencies
import org.jetbrains.kotlin.gradle.targets.js.npm.fixSemver

// TODO remove again in KT-89806
@DisableCachingByDefault(because = "Converts one small file, not worth caching")
internal abstract class ConvertReportJsonToPackageJsonTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val reportFile: RegularFileProperty

    @get:Input
    abstract val packageVersion: Property<String>

    @get:Input
    abstract val extension: Property<String>

    @get:OutputFile
    abstract val packageJsonFile: RegularFileProperty

    @TaskAction
    protected fun convert() {
        val packageJson = readNpmDependencyReport(reportFile.get().asFile).toPackageJson(fixSemver(packageVersion.get()))
        packageJson.main = "${packageJson.name}.${extension.get()}"
        packageJson.removeFileDependencies()
        packageJson.saveTo(packageJsonFile.get().asFile)
    }
}
