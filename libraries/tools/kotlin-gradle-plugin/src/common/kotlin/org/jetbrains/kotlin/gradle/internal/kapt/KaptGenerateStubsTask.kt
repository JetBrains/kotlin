/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.gradle.internal

import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.Incremental
import org.gradle.work.NormalizeLineEndings
import org.gradle.workers.WorkerExecutor
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpJvmCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpNonBtaArguments
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext
import org.jetbrains.kotlin.gradle.report.BuildReportMode
import org.jetbrains.kotlin.gradle.tasks.K2MultiplatformStructure
import org.jetbrains.kotlin.gradle.tasks.KaptGenerateStubs
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.tasks.toSingleCompilerPluginOptions
import org.jetbrains.kotlin.gradle.utils.KotlinJvmCompilerOptionsDefault
import org.jetbrains.kotlin.gradle.utils.toPathsArray
import javax.inject.Inject

@CacheableTask
abstract class KaptGenerateStubsTask @Inject constructor(
    project: Project,
    workerExecutor: WorkerExecutor,
    objectFactory: ObjectFactory,
) : KotlinCompile(
    objectFactory.KotlinJvmCompilerOptionsDefault(project),
    workerExecutor,
    objectFactory
), KaptGenerateStubs {

    // Bug in Gradle - without this override Gradle complains @Internal is not
    // compatible with @Classpath and @Incremental annotations
    @get:Internal
    abstract override val libraries: ConfigurableFileCollection

    /**
     * [K2MultiplatformStructure] is not required for Kapt stubs
     */
    @InternalKotlinGradlePluginApi
    @get:Internal
    override val multiplatformStructure: K2MultiplatformStructure get() = super.multiplatformStructure

    /* Used as input as empty kapt classpath should not trigger stub generation, but a non-empty one should. */
    @Input
    fun getIfKaptClasspathIsPresent() = !kaptClasspath.isEmpty

    @get:Input
    abstract val verbose: Property<Boolean>

    /**
     * Changes in this additional sources will trigger stubs regeneration,
     * but the sources themselves will not be used to find kapt annotations and generate stubs.
     */
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:Incremental
    abstract val additionalSources: ConfigurableFileCollection

    override fun skipCondition(): Boolean = sources.isEmpty && javaSources.isEmpty

    // Task need to run even if there is no Kotlin sources, but only Java
    @get:Incremental
    @get:NormalizeLineEndings
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.RELATIVE)
    override val sources: FileCollection = super.sources

    @get:Internal
    override val scriptSources: FileCollection = objectFactory.fileCollection()

    @get:Internal
    abstract val kotlinCompileDestinationDirectory: DirectoryProperty

    override val incrementalProps: List<FileCollection>
        get() = listOf(
            sources,
            javaSources,
            commonSourceSet,
            classpathSnapshotProperties.classpathSnapshot
        )

    @OptIn(ExperimentalCompilerArgument::class)
    override fun createJvmCompilationArguments(context: CreateCompilerArgumentsContext): KgpJvmCompilationArguments {
        val nonBtaArguments = KgpNonBtaArguments()
        return context.contribute(KgpJvmCompilationArguments(destinationDirectory.get().asFile)) {
            primitive { args ->
                val compilerArguments = args.compilerArguments
                compilerArguments[JvmCompilerArguments.X_ALLOW_NO_SOURCE_FILES] = true

                KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(compilerOptions, compilerArguments)

                requireNotNull(compilerArguments[JvmCompilerArguments.MODULE_NAME])

                // Copied from KotlinCompile
                if (reportingSettings().buildReportMode == BuildReportMode.VERBOSE) {
                    compilerArguments[CommonCompilerArguments.X_REPORT_PERF] = true
                }

                val pluginOptionsWithKapt = pluginOptions.toSingleCompilerPluginOptions()
                    .withWrappedKaptOptions(withApClasspath = kaptClasspath)

                nonBtaArguments.pluginOptions = pluginOptionsWithKapt.arguments

                compilerArguments[CommonToolArguments.VERBOSE] = verbose.get()
            }

            pluginClasspath { _ ->
                nonBtaArguments.pluginClasspaths = runSafe {
                    listOfNotNull(
                        pluginClasspath, kotlinPluginData?.orNull?.classpath
                    ).reduce(FileCollection::plus).toPathsArray().toList()
                }.orEmpty()
            }

            dependencyClasspath { args ->
                args.compilerArguments[JvmCompilerArguments.CLASSPATH] =
                    runSafe { libraries.toList().filter { it.exists() } }.orEmpty().map { it.absoluteFile.toPath() }
                args.compilerArguments[JvmCompilerArguments.X_FRIEND_PATHS] = friendPaths.map { it.normalize().absoluteFile.toPath() }
            }

            sources { args ->
                args.sources = (scriptSources.asFileTree.files + javaSources.files + sources.asFileTree.files).toList()
            }
        }.also(nonBtaArguments::recordTo)
    }
}
