/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.native.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.tasks.registerTask
import org.jetbrains.kotlin.gradle.utils.loadSingleKlib
import org.jetbrains.kotlin.gradle.utils.lowerCamelCaseName
import org.jetbrains.kotlin.konan.library.generateSdkBindingsTemplate

@CacheableTask
internal abstract class GenerateSdkBindings : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val libraries: ConfigurableFileCollection

    @get:OutputFile
    abstract val template: RegularFileProperty

    @TaskAction
    fun generate() {
        val dependencies = libraries.files.filter { it.isDirectory || (it.isFile && it.extension == "klib") }.map {
            checkNotNull(loadSingleKlib(it, logger)) { "Cannot read SDK requirements from '$it'." }
        }
        val output = template.get().asFile
        output.parentFile.mkdirs()
        output.writeText(generateSdkBindingsTemplate(dependencies))
        logger.lifecycle("Wrote SDK implementation templates to $output")
    }
}

internal fun KotlinNativeTarget.registerSdkBindingsTask() {
    val taskName = lowerCamelCaseName("generate", name, "bindings")
    project.registerTask<GenerateSdkBindings>(taskName) { task ->
        task.group = "build setup"
        task.description = "Generates templates for SDK functions required by the dependencies of '$name'."
        task.libraries.from({ compilations.getByName("main").compileDependencyFiles })
        task.template.set(project.layout.buildDirectory.file("generated/$taskName/SdkBindings.kt"))
    }
}
