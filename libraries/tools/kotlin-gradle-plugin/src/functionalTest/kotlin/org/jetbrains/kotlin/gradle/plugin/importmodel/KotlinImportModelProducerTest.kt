/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.jvm.JvmTestSuite
import org.gradle.api.tasks.TaskDependency
import org.gradle.api.tasks.bundling.Jar
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testing.base.TestingExtension
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.DATA_PATH
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.kotlinExtension
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.kotlinToolingVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinAndroidTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.BaseModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.ProjectModel
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.parameters as dependenciesParameters
import org.jetbrains.kotlin.importmodels.proto.SourceRoot
import org.jetbrains.kotlin.importmodels.proto.Version
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import java.io.File
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KotlinImportModelProducerTest {
    @Test
    fun `serves base and project information for a Kotlin JVM project`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(
            listOf(
                KotlinImportModelIds.BASE,
                KotlinImportModelIds.PROJECT_INFORMATION,
                // One compilationUnit and three dependencies requests per unit, units ordered by id
                KotlinImportModelIds.COMPILATION_UNIT,
                KotlinImportModelIds.DEPENDENCIES,
                KotlinImportModelIds.DEPENDENCIES,
                KotlinImportModelIds.DEPENDENCIES,
                KotlinImportModelIds.COMPILATION_UNIT,
                KotlinImportModelIds.DEPENDENCIES,
                KotlinImportModelIds.DEPENDENCIES,
                KotlinImportModelIds.DEPENDENCIES,
            ),
            producer.enumerateRequests().map { it.modelId },
        )

        val base = producer.serveRequest(KotlinImportModelIds.BASE, null).baseModel()
        assertEquals(KotlinImportModelIds.BASE, base.id)
        assertVersionEquals(project.kotlinToolingVersion, base.pluginVersion)
        assertEquals(listOf(BaseModel.Capability.CAPABILITY_KOTLIN_JVM), base.capabilitiesList)

        val projectModel = producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null).projectModel()
        assertEquals(KotlinImportModelIds.PROJECT_INFORMATION, projectModel.id)
        assertEquals(listOf(":|jvm|main", ":|jvm|test"), projectModel.compilationUnitIdsList.map { it.value })
    }

    @Test
    fun `lists every Kotlin compilation of the JVM target`() {
        val project = buildProjectWithJvm { kotlinJvmExtension.target.compilations.create("integrationTest") }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val projectModel = producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null).projectModel()
        assertEquals(
            listOf(":|jvm|integrationTest", ":|jvm|main", ":|jvm|test"),
            projectModel.compilationUnitIdsList.map { it.value },
        )
    }

    @Test
    fun `serves the same request twice in one build with identical bytes`() {
        // Holds within one KGP version only: Protobuf serialization is not canonical across versions
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)
        val parameters = compilationUnitRequestParameters(project.importModelUnits().singleNamed("main"))

        assertContentEquals(
            producer.serveRequest(KotlinImportModelIds.BASE, null),
            producer.serveRequest(KotlinImportModelIds.BASE, null),
        )
        assertContentEquals(
            producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null),
            producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null),
        )
        assertContentEquals(
            producer.serveRequest(KotlinImportModelIds.COMPILATION_UNIT, parameters),
            producer.serveRequest(KotlinImportModelIds.COMPILATION_UNIT, parameters),
        )
        val dependenciesParameters = dependenciesRequestParameters(
            project.importModelUnits().singleNamed("main"),
            DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
        )
        assertContentEquals(
            producer.serveRequest(KotlinImportModelIds.DEPENDENCIES, dependenciesParameters),
            producer.serveRequest(KotlinImportModelIds.DEPENDENCIES, dependenciesParameters),
        )
    }

    @Test
    fun `serves a compilation unit with its roots, outputs and purpose`() {
        val project = buildProjectWithCompilerRefIndexPinned(false)
        project.tasks.withType(KotlinCompile::class.java).configureEach { task ->
            task.kotlinCompilerVersion.set(pinnedCompilerVersion)
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(KotlinImportModelIds.COMPILATION_UNIT, model.id)
        assertEquals(":|jvm|main", model.parameters.compilationUnitId.value)
        assertEquals("main", model.name)
        assertEquals(CompilationUnitModel.Platform.PLATFORM_JVM, model.platform)
        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_MAIN, model.purpose)
        assertEquals("jvm", model.targetName)
        // A version distinct from KGP's own proves the model echoes the task's, not the plugin's
        assertVersionEquals(pinnedCompilerVersion, model.compilerVersion)

        assertEquals(
            listOf("src/main/java", "src/main/kotlin", "src/main/resources"),
            model.sourceRootsList.map { it.path },
        )
        assertEquals(
            listOf(
                SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE,
                SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE,
                SourceRoot.Kind.SOURCE_ROOT_KIND_RESOURCE,
            ),
            model.sourceRootsList.map { it.kind },
        )
        // The plugin adds the Java root to the Kotlin sources, and a root shared with the
        // Java sources is not pure Kotlin; a resource root never is
        assertEquals(listOf(false, true, false), model.sourceRootsList.map { it.isPureKotlin })

        assertEquals(listOf("build/classes/kotlin/main"), model.outputsList.map { it.path })
        assertEquals(listOf(CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES), model.outputsList.map { it.kind })
    }

    @Test
    fun `serves classes only when the Build Tools API does not run the compilation`() {
        val project = buildProjectWithCompilerRefIndexPinned(true)
        project.tasks.withType(KotlinCompile::class.java).configureEach { task ->
            task.runViaBuildToolsApi.set(false)
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(listOf(CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES), model.outputsList.map { it.kind })
    }

    @Test
    fun `serves classes only when incremental compilation is off`() {
        val project = buildProjectWithCompilerRefIndexPinned(true)
        project.propertiesExtension.set("kotlin.incremental", false)
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(listOf(CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES), model.outputsList.map { it.kind })
    }

    @Test
    fun `serves the test and test fixtures purposes of their units`() {
        val project = buildProjectWithJvm { plugins.apply("java-test-fixtures") }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val purposes = listOf("main", "test", "testFixtures").associate { name ->
            name to producer.serveCompilationUnit(project, name).purpose
        }

        assertEquals(
            mapOf(
                "main" to CompilationUnitModel.Purpose.COMPILATION_PURPOSE_MAIN,
                "test" to CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST,
                "testFixtures" to CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST_FIXTURES,
            ),
            purposes,
        )
    }

    @Test
    fun `answers TEST for a compilation a registered JVM test suite owns`() {
        // The suite registration creates its source set, so the Kotlin plugin serves its compilation
        val project = buildProjectWithJvm {
            extensions.getByType(TestingExtension::class.java).suites
                .register("functionalTest", JvmTestSuite::class.java)
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "functionalTest").purpose)
        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_MAIN, producer.serveCompilationUnit(project, "main").purpose)
    }

    @Test
    fun `answers TEST for a suite whose Java directories are empty`() {
        val project = buildProjectWithJvm {
            extensions.getByType(TestingExtension::class.java).suites
                .register("suiteUnderTest", JvmTestSuite::class.java) { suite ->
                    suite.sources.java.setSrcDirs(emptyList<String>())
                }
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "suiteUnderTest").purpose)
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @Test
    fun `answers TEST for a compilation sharing source roots with a differently named suite`() {
        val project = buildProjectWithJvm {
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.create("shared")
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.create("unrelated")
            kotlinExtension.sourceSets.getByName("shared").generatedKotlin.srcDir("src/shared/generated")
            extensions.getByType(TestingExtension::class.java).suites
                .register("suiteUnderTest", JvmTestSuite::class.java) { suite ->
                    suite.sources.java.setSrcDirs(listOf(project.file("src/shared/generated/jvm")))
                }
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "shared").purpose)
        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "suiteUnderTest").purpose)
        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_UNSPECIFIED, producer.serveCompilationUnit(project, "unrelated").purpose)
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @Test
    fun `answers TEST for a compilation sharing only a generated root with a differently named suite`() {
        val project = buildProjectWithJvm {
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.create("shared")
            extensions.getByType(TestingExtension::class.java).suites
                .register("suiteUnderTest", JvmTestSuite::class.java) { suite ->
                    suite.sources.java.setSrcDirs(emptyList<String>())
                }
            kotlinExtension.sourceSets.getByName("shared").generatedKotlin.setSrcDirs(listOf(project.file("src/shared/generated")))
            kotlinExtension.sourceSets.getByName("suiteUnderTest").generatedKotlin.setSrcDirs(listOf(project.file("src/shared/generated")))
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "shared").purpose)
        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "suiteUnderTest").purpose)
    }

    @Test
    fun `answers TEST for a compilation sharing only a Java root with a differently named suite`() {
        val project = buildProjectWithJvm {
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.create("shared")
            kotlinExtension.sourceSets.getByName("shared").kotlin.setSrcDirs(listOf(project.file("src/shared/kotlinOnly")))
            extensions.getByType(TestingExtension::class.java).suites
                .register("suiteUnderTest", JvmTestSuite::class.java) { suite ->
                    suite.sources.java.setSrcDirs(listOf(project.file("src/shared/java")))
                }
            kotlinExtension.sourceSets.getByName("suiteUnderTest").kotlin.setSrcDirs(listOf(project.file("src/suiteUnderTest/kotlinOnly")))
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "shared").purpose)
    }

    @Test
    fun `answers TEST for a compilation whose root contains a suite's sources`() {
        val project = buildProjectWithJvm {
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.create("custom")
            kotlinExtension.sourceSets.getByName("custom").kotlin.setSrcDirs(listOf(project.file("src")))
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "custom").purpose)
    }

    @Test
    fun `answers TEST for a fixtures compilation a suite claims`() {
        val project = buildProjectWithJvm {
            plugins.apply("java-test-fixtures")
            extensions.getByType(TestingExtension::class.java).suites
                .register("suiteUnderTest", JvmTestSuite::class.java) { suite ->
                    suite.sources.java.setSrcDirs(listOf(project.file("src/testFixtures/java")))
                }
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST, producer.serveCompilationUnit(project, "testFixtures").purpose)
    }

    @Test
    fun `maps a target to its id key and wire platform`() {
        // The mapping's non-JVM branch serves no unit today; a KMP project's metadata target covers it,
        // and a named jvm target pins the key passthrough (the plain-JVM unit ids cover the name fallback)
        val project = buildProjectWithMPP { kotlin { jvm("desktop") } }
        project.evaluate()

        val targets = (project.kotlinExtension as KotlinMultiplatformExtension).targets
        val desktopView = targets.single { it.targetName == "desktop" }.toImportModelTarget()
        val metadataView = targets.single { it.platformType == KotlinPlatformType.common }.toImportModelTarget()
        assertEquals("desktop", desktopView.key)
        assertEquals(CompilationUnitModel.Platform.PLATFORM_JVM, desktopView.platform)
        assertEquals("metadata", metadataView.key)
        assertEquals(CompilationUnitModel.Platform.PLATFORM_UNSPECIFIED, metadataView.platform)

        // An unnamed Android target keeps an empty key: the jvm fallback lives in the jvm branch only
        val androidView = project.objects.KotlinAndroidTarget(project).toImportModelTarget()
        assertEquals("", androidView.key)
        assertEquals(CompilationUnitModel.Platform.PLATFORM_UNSPECIFIED, androidView.platform)
    }

    @Test
    fun `serves one source set per compilation, a dependsOn edge leaking no roots`() {
        // A dependsOn edge puts the extra source set in the compilation's closure, which
        // allKotlinSourceSets would read; the unit serves only the compilation's own set
        val project = buildProjectWithJvm {
            val extra = kotlinExtension.sourceSets.create("extra")
            extra.kotlin.srcDir("src/extra/kotlin")
            kotlinExtension.sourceSets.getByName("main").dependsOn(extra)
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        // The edge really reaches the compilation's closure, where allKotlinSourceSets reads
        val mainUnit = project.importModelUnits().singleNamed("main")
        assertEquals(listOf("extra", "main"), mainUnit.compilation.allKotlinSourceSets.map { it.name }.sorted())

        val model = producer.serveMainCompilationUnit(project)

        // The roots keep no order contract, so they compare sorted
        assertEquals(
            listOf("src/main/java", "src/main/kotlin", "src/main/resources"),
            model.sourceRootsList.map { it.path }.sorted(),
        )
    }

    @Test
    fun `serves a named target's unit with its target name`() {
        // No served project provides a named target's unit, so the test constructs one
        val project = buildProjectWithMPP { kotlin { jvm("desktop") } }
        project.evaluate()

        val desktop = (project.kotlinExtension as KotlinMultiplatformExtension).targets.single { it.targetName == "desktop" }
        val unit = ImportModelUnit(
            id = compilationUnitId { value = "desktop|main" },
            compilation = desktop.compilations.getByName("main"),
        )
        val model = project.compilationUnitImportModel(parameters { compilationUnitId = unit.id }, unit)

        assertEquals("desktop", model.targetName)
    }

    @Test
    fun `serves an unknown purpose as unspecified`() {
        val project = buildProjectWithJvm { kotlinJvmExtension.target.compilations.create("integrationTest") }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveCompilationUnit(project, "integrationTest")

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_UNSPECIFIED, model.purpose)
    }

    @Test
    fun `serves the CRI output beside classes when the Build Tools API and CRI are enabled`() {
        val project = buildProjectWithCompilerRefIndexPinned(true)
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(
            listOf(
                CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES,
                CompilationUnitModel.Output.Kind.OUTPUT_KIND_CRI,
            ),
            model.outputsList.map { it.kind },
        )
        assertEquals(model.outputsList.map { it.path }.distinct(), model.outputsList.map { it.path })
        assertEquals(model.outputsList.map { it.path }.sorted(), model.outputsList.map { it.path })
        model.outputsList.forEach { output ->
            assertEquals(
                listOf(":compileKotlin"),
                output.producingActionsList.map { it.gradleAction.taskPath },
            )
        }
    }

    @Test
    fun `serves classes only when CRI is not enabled`() {
        val project = buildProjectWithCompilerRefIndexPinned(false)
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(listOf(CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES), model.outputsList.map { it.kind })
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @Test
    fun `serves the kind of each declaration, the generated kind winning shared paths`() {
        val project = buildProjectWithJvm {
            fun generator(name: String, output: String) = tasks.register(name) { task ->
                task.outputs.dir(project.layout.buildDirectory.dir(output))
            }
            val generateFirst = generator("generateFirst", "generated/first")
            val generateThird = generator("generateThird", "generated/third")
            val generateSharedGenerated = generator("generateSharedGenerated", "generated/shared")
            val generateSharedSource = generator("generateSharedSource", "generated/shared")
            val generateResources = generator("generateResources", "generated/resources")

            kotlinExtension.sourceSets.getByName("main").apply {
                generatedKotlin.apply {
                    srcDir(generateFirst)
                    srcDir(generateSharedGenerated)
                }
                // A generator declared through the kotlin or resource directories themselves
                // keeps the kind of its declaration
                kotlin.srcDir(generateThird)
                kotlin.srcDir(generateSharedSource)
                resources.srcDir(generateResources)
            }
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED, model.kindOf("build/generated/first"))
        assertEquals(SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE, model.kindOf("build/generated/third"))
        assertEquals(SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED, model.kindOf("build/generated/shared"))
        assertEquals(SourceRoot.Kind.SOURCE_ROOT_KIND_RESOURCE, model.kindOf("build/generated/resources"))
    }

    @Test
    fun `serves both output kinds when classes and CRI share a path`() {
        // One directory carries two semantic outputs; deduplicating by path would drop one
        val project = buildProjectWithCompilerRefIndexPinned(true)
        project.evaluate()
        val compileTask = project.tasks.getByName("compileKotlin") as KotlinCompile
        compileTask.destinationDirectory.set(
            compileTask.taskBuildCacheableOutputDirectory.get().dir(DATA_PATH),
        )
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(1, model.outputsList.map { it.path }.distinct().size)
        assertEquals(
            listOf(
                CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES,
                CompilationUnitModel.Output.Kind.OUTPUT_KIND_CRI,
            ),
            model.outputsList.map { it.kind },
        )
    }

    @Test
    fun `serves a Kotlin root with a nested Java root as not pure`() {
        val project = buildProjectWithJvm {
            kotlinExtension.sourceSets.getByName("main").kotlin.srcDir("src/shared")
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.getByName("main").java.srcDir("src/shared/java")
        }
        project.evaluate()

        assertRootNotPure(project, "src/shared")
    }

    @Test
    fun `serves a Kotlin root nested in a Java root as not pure`() {
        val project = buildProjectWithJvm {
            extensions.getByType(JavaPluginExtension::class.java).sourceSets.getByName("main").java.srcDir("src/shared")
            kotlinExtension.sourceSets.getByName("main").kotlin.srcDir("src/shared/kotlin")
        }
        project.evaluate()

        assertRootNotPure(project, "src/shared/kotlin")
    }

    @Test
    fun `answers a failed compiler-version lookup with INTERNAL_ERROR and its message`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        project.tasks.withType(KotlinCompile::class.java).configureEach { task ->
            task.kotlinCompilerVersion.set(
                project.provider { throw GradleException("the build-tools classpath does not resolve") },
            )
        }
        val producer = KotlinImportModelProducer(project)

        val compileTask = project.tasks.getByName("compileKotlin") as KotlinCompile
        val failure = assertFailsWith<RuntimeException> { compileTask.kotlinCompilerVersion.get() }
        assertMainUnitAnswersInternalError(project, producer, failure.message)
    }

    @Test
    fun `serves a unit without the compiler version when its lookup yields none`() {
        // The build-tools classpath can resolve no version without throwing
        val project = buildProjectWithJvm { }
        project.evaluate()
        project.tasks.withType(KotlinCompile::class.java).configureEach { task ->
            task.kotlinCompilerVersion.set(project.provider { null })
        }
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_MAIN, model.purpose)
        assertFalse(model.hasCompilerVersion())
    }

    @Test
    fun `answers unknown model ids with UNKNOWN_MODEL_ID`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, producer.serveRequest("unknownModel", null).errorType())
        assertEquals(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, producer.serveRequest(null, null).errorType())
    }

    @Test
    fun `serves a multiplatform project the base model and an empty project model`() {
        val project = buildProjectWithMPP { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        // No Kotlin JVM plugin applies, so no units and no capability serve
        assertEquals(
            listOf(KotlinImportModelIds.BASE, KotlinImportModelIds.PROJECT_INFORMATION),
            producer.enumerateRequests().map { it.modelId },
        )
        assertEquals(0, producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null).projectModel().compilationUnitIdsCount)
        // Any unit request answers UNSUPPORTED_MODEL_PARAMS: the project serves no units
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            producer.serveRequest(
                KotlinImportModelIds.COMPILATION_UNIT,
                parameters { compilationUnitId = compilationUnitId { value = ":|jvm|main" } }.toByteArray(),
            ).errorType(),
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            producer.serveRequest(
                KotlinImportModelIds.DEPENDENCIES,
                dependenciesParameters {
                    compilationUnitId = compilationUnitId { value = ":|jvm|main" }
                    scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
                    coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
                }.toByteArray(),
            ).errorType(),
        )
        // Multiplatform projects report no capability until their models are served by the later tickets
        assertEquals(
            emptyList<BaseModel.Capability>(),
            producer.serveRequest(KotlinImportModelIds.BASE, null).baseModel().capabilitiesList,
        )
    }

    @Test
    fun `serves a KMP project with a jvm target the empty project model`() {
        // A KMP jvm target has Kotlin/JVM compilations, but its per-target models are the KMP tickets' work
        val project = buildProjectWithMPP { kotlin { jvm() } }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(
            listOf(KotlinImportModelIds.BASE, KotlinImportModelIds.PROJECT_INFORMATION),
            producer.enumerateRequests().map { it.modelId },
        )
        assertEquals(0, producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null).projectModel().compilationUnitIdsCount)
    }

    @Test
    fun `answers parameters for a parameterless model with UNSUPPORTED_MODEL_PARAMS`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.BASE, byteArrayOf(0)).errorType(),
        )
        // Zero-length bytes count as parameters, so the parameterless models answer them too
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.BASE, ByteArray(0)).errorType(),
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, ByteArray(0)).errorType(),
        )
    }

    @Test
    fun `answers absent, malformed, or empty unit parameters with UNKNOWN_MODEL_PARAMS`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        // Absent parameters
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.COMPILATION_UNIT, null).errorType(),
        )
        // Malformed bytes
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.COMPILATION_UNIT, byteArrayOf(-1, -1, -1)).errorType(),
        )
        // Zero-length bytes count as parameters but carry nothing, so they answer like absent ones
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.COMPILATION_UNIT, ByteArray(0)).errorType(),
        )
    }

    @Test
    fun `propagates a parser's own failure past the typed errors`() {
        // Only a decode failure answers UNKNOWN_MODEL_PARAMS: a parser's own validation
        // failure escapes the request helper, so the serving answers INTERNAL_ERROR
        val failure = assertFailsWith<IllegalArgumentException> {
            parseModelParameters("compilationUnit", byteArrayOf(1)) { _ ->
                throw IllegalArgumentException("the parser rejected the parameters")
            }
        }

        assertEquals("the parser rejected the parameters", failure.message)
    }

    @Test
    fun `answers parameters that carry no unit id with WRONG_MODEL_PARAMS`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        // The bytes deserialize, but the required value is missing
        assertEquals(
            Error.Type.ERROR_TYPE_WRONG_MODEL_PARAMS,
            producer.serveRequest(
                KotlinImportModelIds.COMPILATION_UNIT,
                parameters { compilationUnitId = compilationUnitId { value = "" } }.toByteArray(),
            ).errorType(),
        )
    }

    @Test
    fun `serves a compilation named testFixtures without the plugin as unspecified`() {
        // The fixtures purpose belongs to the compilation the java-test-fixtures plugin
        // creates; the name alone is not the role
        val project = buildProjectWithJvm { kotlinJvmExtension.target.compilations.create("testFixtures") }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveCompilationUnit(project, "testFixtures")

        assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_UNSPECIFIED, model.purpose)
    }

    @Test
    fun `answers a unit the project does not serve with UNSUPPORTED_MODEL_PARAMS`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)
        val foreignUnitParameters = parameters {
            compilationUnitId = compilationUnitId { value = ":|jvm|foreignUnit" }
        }.toByteArray()

        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.COMPILATION_UNIT, foreignUnitParameters).errorType(),
        )
    }

    @Test
    fun `answers a failing unit production with INTERNAL_ERROR and its message`() {
        // The failure rides a compilation-unit request, so the answer carries the failure's own
        // message, not a wrapping artifact of the serving
        val project = buildProjectWithJvm { }
        project.evaluate()
        project.tasks.withType(KotlinCompile::class.java).configureEach { task ->
            task.destinationDirectory.set(project.provider { throw GradleException("the classes directory cannot resolve") })
        }
        val producer = KotlinImportModelProducer(project)

        // The same wrapped failure the producer runs into, captured for its exact wording;
        // the message assertion below, not the type, pins it
        val compileTask = project.tasks.getByName("compileKotlin") as KotlinCompile
        val failure = assertFailsWith<RuntimeException> { compileTask.destinationDirectory.get() }
        assertMainUnitAnswersInternalError(project, producer, failure.message)
    }

    private fun assertMainUnitAnswersInternalError(project: Project, producer: KotlinImportModelProducer, failureMessage: String?) {
        assertAnswersInternalError(
            producer.serveRequest(
                KotlinImportModelIds.COMPILATION_UNIT,
                compilationUnitRequestParameters(project.importModelUnits().singleNamed("main")),
            ),
            KotlinImportModelIds.COMPILATION_UNIT,
            failureMessage,
        )
    }

    private fun assertAnswersInternalError(resultBytes: ByteArray, modelId: String, failureMessage: String?) {
        val error = Result.parseFrom(resultBytes).error
        assertEquals(Error.Type.ERROR_TYPE_INTERNAL_ERROR, error.errorType)
        assertEquals("Failed to produce Kotlin import model '$modelId': $failureMessage", error.errorMessage)
    }

    @Test
    fun `serves the ordered compile classpath with binary, file and project entries`() {
        val root = buildProject()
        // The `producer` project's default stdlib dependency would reach the consumer's
        // classpath through the project dependency, and nothing resolves it in this test
        buildProjectWithJvm(
            { withParent(root).withName("producer") },
            preApplyCode = noDefaultStdlib,
        ) { }
        val consumer = buildProjectWithJvm(
            { withParent(root).withName("consumer") },
            preApplyCode = noDefaultStdlib,
        ) {
            val first = rootDir.resolve("first.jar").also { it.writeBytes(byteArrayOf()) }
            val second = rootDir.resolve("second.jar").also { it.writeBytes(byteArrayOf()) }
            val third = rootDir.resolve("third.jar").also { it.writeBytes(byteArrayOf()) }
            dependencies.add("implementation", files(first))
            dependencies.add("implementation", project(":producer"))
            dependencies.add("implementation", files(second))
            // A jar the test configuration alone carries, so its model cannot be the main unit's
            dependencies.add("testImplementation", files(third))
        }
        // A real module from a minimal maven repository: a resolvable binary entry needs a
        // published jar, and the mocked metadata of the test infrastructure resolves with none
        consumer.publishModuleToTestRepository("org.example", "library", "1.0")
        consumer.dependencies.add("implementation", "org.example:library:1.0")
        root.evaluate()
        consumer.evaluate()

        val compilation = consumer.kotlinJvmExtension.target.compilations.getByName("main")
        val compilerClasspath = compilation.compileDependencyFiles.toList().map { it.absolutePath }
        val model = KotlinImportModelProducer(consumer).serveMainDependencies(consumer)

        // Nothing changes the classpath here, so the model's order is the compiler's
        assertEquals(compilerClasspath, model.classpathEntriesList.map { model.artifactFileOf(it) })
        assertTrue(model.classpathEntriesList.all { it.hasBinary() xor it.hasProject() })

        val library = model.classpathEntriesList.single { it.hasBinary() && it.binary.hasCoordinates() }.binary
        assertEquals("org.example", library.coordinates.group)
        assertEquals("library", library.coordinates.module)
        assertEquals("1.0", library.coordinates.version)

        assertEquals(
            listOf("first.jar", "second.jar"),
            model.classpathEntriesList.filter { it.hasBinary() && !it.binary.hasCoordinates() }
                .map { it.binary.artifactPath.relativePath },
        )

        val projectEntry = model.classpathEntriesList.single { it.hasProject() }.project
        assertEquals(":", projectEntry.buildPath)
        assertEquals(":producer", projectEntry.projectPath)
        // The unbuilt producer contributes its declared jar location, not a duplicate binary entry
        assertTrue(projectEntry.artifactPath.relativePath.isNotEmpty())
        assertTrue(model.classpathEntriesList.none { it.hasBinary() && it.binary.artifactPath == projectEntry.artifactPath })

        // The test unit serves its own configuration's resolution: the main compilation's
        // outputs are on the compiler's classpath outside the configuration
        val testModel = KotlinImportModelProducer(consumer).serveDependencies(
            consumer.importModelUnits().singleNamed("test"),
            DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
        )
        val testConfigurationFiles = consumer.kotlinJvmExtension.target.compilations.getByName("test")
            .internal.configurations.compileDependencyConfiguration
            .incoming.artifactView { view -> view.isLenient = true }.artifacts
            .artifactFiles.files.toList().map { it.absolutePath }
        assertEquals(testConfigurationFiles, testModel.classpathEntriesList.map { testModel.artifactFileOf(it) })
        assertTrue(
            testModel.classpathEntriesList.none { entry ->
                Paths.get(testModel.artifactFileOf(entry)).invariantSeparatorsPathString.endsWith("build/classes/kotlin/main")
            },
        )
    }

    @Test
    fun `serves the compile and runtime scopes from their own resolutions`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { }
        val implementationJar = project.rootDir.resolve("implementation.jar").also { it.writeBytes(byteArrayOf()) }
        val compileOnlyJar = project.rootDir.resolve("compile-only.jar").also { it.writeBytes(byteArrayOf()) }
        val runtimeOnlyJar = project.rootDir.resolve("runtime-only.jar").also { it.writeBytes(byteArrayOf()) }
        project.dependencies.add("implementation", project.files(implementationJar))
        project.dependencies.add("compileOnly", project.files(compileOnlyJar))
        project.dependencies.add("runtimeOnly", project.files(runtimeOnlyJar))
        project.dependencies.add("runtimeOnly", "org.jetbrains.missing:absent:1.0")
        project.evaluate()

        val producer = KotlinImportModelProducer(project)
        val mainUnit = project.importModelUnits().singleNamed("main")
        val compile = producer.serveDependencies(mainUnit, DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE)
        val runtime = producer.serveDependencies(mainUnit, DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME)

        assertEquals(listOf("compile-only.jar", "implementation.jar"), compile.sortedBinaryRelativePaths())
        assertEquals(listOf("implementation.jar", "runtime-only.jar"), runtime.sortedBinaryRelativePaths())
        // The compile classpath never resolves the runtime-only module, so only the runtime model reports it
        assertEquals(0, compile.unresolvedDependenciesCount)
        val unresolved = runtime.unresolvedDependenciesList.single()
        assertEquals("org.jetbrains.missing", unresolved.coordinates.group)
        assertEquals("absent", unresolved.coordinates.module)
    }

    @Test
    fun `serves the testFixtures unit's runtime classpath from its runtime-only dependencies`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { plugins.apply("java-test-fixtures") }
        val fixturesOnlyJar = project.rootDir.resolve("fixtures-only.jar").also { it.writeBytes(byteArrayOf()) }
        project.dependencies.add("testFixturesRuntimeOnly", project.files(fixturesOnlyJar))
        project.evaluate()

        val producer = KotlinImportModelProducer(project)
        val fixturesUnit = project.importModelUnits().singleNamed("testFixtures")

        assertTrue(
            "fixtures-only.jar" in producer
                .serveDependencies(fixturesUnit, DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME)
                .sortedBinaryRelativePaths()
        )
        assertFalse(
            "fixtures-only.jar" in producer
                .serveDependencies(fixturesUnit, DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE)
                .sortedBinaryRelativePaths()
        )
    }

    @Test
    fun `serves the compiler plugins of the compilation's own configuration in that unit only`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { plugins.apply("java-test-fixtures") }
        val projectPlugin = project.rootDir.resolve("project-plugin.jar").also { it.writeBytes(byteArrayOf()) }
        val fixturesPlugin = project.rootDir.resolve("fixtures-plugin.jar").also { it.writeBytes(byteArrayOf()) }
        project.dependencies.add("kotlinCompilerPluginClasspath", project.files(projectPlugin))
        val fixturesPluginConfiguration = project.kotlinJvmExtension.target.compilations.getByName("testFixtures")
            .internal.configurations.pluginConfiguration.name
        project.dependencies.add(fixturesPluginConfiguration, project.files(fixturesPlugin))
        project.evaluate()

        val producer = KotlinImportModelProducer(project)
        fun pluginPathsOf(unitName: String) = producer.serveDependencies(
            project.importModelUnits().singleNamed(unitName),
            DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN,
        ).sortedBinaryRelativePaths()

        // The compilation's plugin configuration extends the project-level classpath, so every unit serves it
        assertEquals(listOf("project-plugin.jar"), pluginPathsOf("main"))
        assertEquals(listOf("project-plugin.jar"), pluginPathsOf("test"))
        assertEquals(listOf("fixtures-plugin.jar", "project-plugin.jar"), pluginPathsOf("testFixtures"))
    }

    @Test
    fun `serves the compile task's own plugin classpath`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { }
        val firstPlugin = project.rootDir.resolve("first-plugin.jar").also { it.writeBytes(byteArrayOf()) }
        val secondPlugin = project.rootDir.resolve("second-plugin.jar").also { it.writeBytes(byteArrayOf()) }
        project.dependencies.add("kotlinCompilerPluginClasspath", project.files(firstPlugin, secondPlugin))
        project.evaluate()
        // The scripting subplugin's artifact resolves nowhere in the test environment and the task's
        // classpath resolves strictly, so a stub module keeps the task's own resolution running
        val scriptingArtifact = project.configurations.getByName("kotlinCompilerPluginClasspathMain")
            .dependencies.single { it.name == "kotlin-scripting-compiler-embeddable" }
        project.publishModuleToTestRepository(scriptingArtifact.group!!, scriptingArtifact.name, scriptingArtifact.version!!)

        val compileTask = project.tasks.getByName("compileKotlin") as KotlinCompile
        val model = KotlinImportModelProducer(project).serveDependencies(
            project.importModelUnits().singleNamed("main"),
            DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN,
        )

        // Nothing reorders the classpath, so the model's order is the task's
        assertEquals(
            compileTask.pluginClasspath.toList().map { it.absolutePath },
            model.classpathEntriesList.map { model.artifactFileOf(it) },
        )
    }

    @Test
    fun `serves the compiler-plugin scope's coordinates and keeps failed selections beside them`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { }
        project.publishModuleToTestRepository("org.example", "compiler-plugin", "1.0")
        project.dependencies.add("kotlinCompilerPluginClasspath", "org.example:compiler-plugin:1.0")
        project.dependencies.add("kotlinCompilerPluginClasspath", "org.jetbrains.missing:absent:1.0")
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveDependencies(
            project.importModelUnits().singleNamed("main"),
            DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN,
        )

        val plugin = model.classpathEntriesList.single { it.hasBinary() && it.binary.hasCoordinates() }.binary
        assertEquals("org.example", plugin.coordinates.group)
        assertEquals("compiler-plugin", plugin.coordinates.module)
        assertEquals("1.0", plugin.coordinates.version)
        // KGP's own scripting plugin fails to resolve here too, so the selection filter names the module
        val unresolved = model.unresolvedDependenciesList.single { it.coordinates.module == "absent" }
        assertEquals("org.jetbrains.missing", unresolved.coordinates.group)
    }

    @Test
    fun `serves a project compiler plugin through the plugin scope`() {
        val root = buildProject()
        val pluginProducer = buildProjectWithJvm(
            { withParent(root).withName("pluginProducer") },
            preApplyCode = noDefaultStdlib,
        ) { }
        val consumer = buildProjectWithJvm(
            { withParent(root).withName("consumer") },
            preApplyCode = noDefaultStdlib,
        ) { }
        consumer.dependencies.add(
            "kotlinCompilerPluginClasspath",
            consumer.dependencies.project(mapOf("path" to ":pluginProducer")),
        )
        root.evaluate()
        consumer.evaluate()

        val model = KotlinImportModelProducer(consumer).serveDependencies(
            consumer.importModelUnits().singleNamed("main"),
            DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN,
        )

        val declaredJar = pluginProducer.tasks.named("jar", Jar::class.java).get().archiveFile.get().asFile.toPath()
        val projectEntry = model.classpathEntriesList.single { it.hasProject() }
        assertEquals(":", projectEntry.project.buildPath)
        assertEquals(":pluginProducer", projectEntry.project.projectPath)
        // The unbuilt producer contributes its declared jar location, not a duplicate binary entry
        assertEquals(declaredJar.toString(), model.artifactFileOf(projectEntry))
        assertEquals(
            root.rootDir.toPath().invariantSeparatorsPathString,
            model.artifactRootsList[projectEntry.project.artifactPath.rootIndex],
        )
        assertTrue(model.classpathEntriesList.none { it.hasBinary() && it.binary.artifactPath == projectEntry.project.artifactPath })
    }

    @Test
    fun `serves artifact paths relative to the project root and their own directories`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { }
        val insideRoot = project.rootDir.resolve("nested").also { it.mkdirs() }.resolve("inside.jar").also { it.writeBytes(byteArrayOf()) }
        val outsideRootDir = project.rootDir.resolveSibling("outside-${System.nanoTime()}")
        try {
            val outsideRoot = outsideRootDir.also { it.mkdirs() }.resolve("outside.jar").also { it.writeBytes(byteArrayOf()) }
            project.dependencies.add("implementation", project.files(insideRoot, outsideRoot))
            project.evaluate()

            val model = KotlinImportModelProducer(project).serveMainDependencies(project)

            val insideEntry = model.classpathEntriesList.single { it.binary.artifactPath.relativePath == "nested/inside.jar" }
            assertEquals(
                project.rootDir.toPath().invariantSeparatorsPathString,
                model.artifactRootsList[insideEntry.binary.artifactPath.rootIndex],
            )
            // A file outside every known root names its own parent directory as the root
            val outsideEntry = model.classpathEntriesList.single { it.binary.artifactPath.relativePath == "outside.jar" }
            assertEquals(
                outsideRootDir.toPath().invariantSeparatorsPathString,
                model.artifactRootsList[outsideEntry.binary.artifactPath.rootIndex],
            )
            assertNotEquals(insideEntry.binary.artifactPath.rootIndex, outsideEntry.binary.artifactPath.rootIndex)
        } finally {
            // The directory sits outside the project's own temp tree, so the test removes it
            outsideRootDir.deleteRecursively()
        }
    }

    @Test
    fun `serves the configuration's resolution when a build replaces the classpath`() {
        val project = buildProjectWithJvm(
            preApplyCode = noDefaultStdlib,
        ) { }
        val localJar = project.rootDir.resolve("local.jar").also { it.writeBytes(byteArrayOf()) }
        project.dependencies.add("implementation", "org.jetbrains.missing:absent:1.0")
        project.dependencies.add("implementation", project.files(localJar))
        project.extensions.getByType(JavaPluginExtension::class.java).sourceSets.getByName("main").compileClasspath =
                project.files(localJar)
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveMainDependencies(project)

        // The replaced classpath is outside the model
        assertEquals(listOf("local.jar"), model.classpathEntriesList.map { it.binary.artifactPath.relativePath })
        val unresolved = model.unresolvedDependenciesList.single()
        assertEquals("org.jetbrains.missing", unresolved.coordinates.group)
    }

    @Test
    fun `reports the failures when every dependency fails`() {
        val project = buildProjectWithJvm(
            preApplyCode = noDefaultStdlib,
        ) { }
        project.dependencies.add("implementation", "org.jetbrains.missing:absent:1.0")
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveMainDependencies(project)

        assertTrue(model.classpathEntriesList.isEmpty())
        val unresolved = model.unresolvedDependenciesList.single()
        assertEquals("org.jetbrains.missing", unresolved.coordinates.group)
        assertEquals("absent", unresolved.coordinates.module)
    }

    @Test
    fun `serves the configuration's resolution when another configuration of the build fails`() {
        val project = buildProjectWithJvm(
            preApplyCode = noDefaultStdlib,
        ) { }
        val extraClasspath = project.configurations.create("extraClasspath") {
            it.isCanBeResolved = true
            it.isCanBeConsumed = false
        }
        project.dependencies.add("extraClasspath", "org.jetbrains.missing:absent:1.0")
        project.extensions.getByType(JavaPluginExtension::class.java).sourceSets.getByName("main").compileClasspath =
                project.files(extraClasspath)
        project.evaluate()

        // The model reads only the compilation's own configuration, which resolves clean and
        // empty, so the other configuration's failure does not reach it
        val model = KotlinImportModelProducer(project).serveMainDependencies(project)
        assertTrue(model.classpathEntriesList.isEmpty())
        assertTrue(model.unresolvedDependenciesList.isEmpty())
    }

    @Test
    fun `serves a failed project selection as an unresolved entry without coordinates`() {
        val root = buildProject()
        buildProjectWithJvm(
            { withParent(root).withName("producer") },
            preApplyCode = noDefaultStdlib,
        ) { }
        val consumer = buildProjectWithJvm(
            { withParent(root).withName("consumer") },
            preApplyCode = noDefaultStdlib,
        ) {
            val localJar = rootDir.resolve("local.jar").also { it.writeBytes(byteArrayOf()) }
            dependencies.add("implementation", files(localJar))
            // A configuration the producer does not carry fails the project selection alone
            dependencies.add(
                "implementation",
                dependencies.project(mapOf("path" to ":producer", "configuration" to "doesNotExist")),
            )
        }
        root.evaluate()
        consumer.evaluate()

        val model = KotlinImportModelProducer(consumer).serveMainDependencies(consumer)

        assertEquals(listOf("local.jar"), model.classpathEntriesList.map { it.binary.artifactPath.relativePath })
        val unresolved = model.unresolvedDependenciesList.single()
        assertFalse(unresolved.hasCoordinates())
        assertTrue(unresolved.failureMessage.isNotEmpty())
    }

    @Test
    fun `answers INTERNAL_ERROR when a resolution hook throws`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) {
            dependencies.add("implementation", files(rootDir.resolve("hooked.jar").also { it.writeBytes(byteArrayOf()) }))
        }
        project.kotlinJvmExtension.target.compilations.getByName("main")
            .internal.configurations.compileDependencyConfiguration
            .incoming.beforeResolve { throw GradleException("resolution hook failure") }
        project.evaluate()

        val result = KotlinImportModelProducer(project).serveRequest(
            KotlinImportModelIds.DEPENDENCIES,
            dependenciesRequestParameters(
                project.importModelUnits().singleNamed("main"),
                DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
            ),
        )

        assertAnswersInternalError(result, KotlinImportModelIds.DEPENDENCIES, "resolution hook failure")
    }

    @Test
    fun `roots a cached artifact at the Gradle user home`() {
        // The system temp dir carries symlinks on macOS, and Gradle canonicalizes the home it
        // is given, so the test names the real path up front
        val gradleUserHome = createTempDirectory().toRealPath()
        try {
            val project = buildProjectWithJvm({ withGradleUserHomeDir(gradleUserHome.toFile()) }, preApplyCode = noDefaultStdlib) { }
            val cachedJar = gradleUserHome.resolve("caches/pin/pinned.jar")
            cachedJar.toFile().parentFile.mkdirs()
            cachedJar.toFile().writeBytes(byteArrayOf())
            project.dependencies.add("implementation", project.files(cachedJar.toFile()))
            project.evaluate()

            val model = KotlinImportModelProducer(project).serveMainDependencies(project)

            val entry = model.classpathEntriesList.single { it.hasBinary() }
            assertEquals("caches/pin/pinned.jar", entry.binary.artifactPath.relativePath)
            assertEquals(
                gradleUserHome.invariantSeparatorsPathString,
                model.artifactRootsList[entry.binary.artifactPath.rootIndex],
            )
        } finally {
            // The directory sits outside the project's own temp tree, so the test removes it
            gradleUserHome.toFile().deleteRecursively()
        }
    }

    @Test
    fun `serves the first component of a file several components expose`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { }
        fun jar(name: String) = project.files(project.rootDir.resolve(name).also { it.writeBytes(byteArrayOf()) })
        val sharedJar = project.publishModuleToTestRepository("org.example", "shared", "1.0")
        project.dependencies.add("implementation", jar("first.jar"))
        project.dependencies.add("implementation", project.files(sharedJar))
        project.dependencies.add("implementation", jar("second.jar"))
        project.dependencies.add("implementation", "org.example:shared:1.0")
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveMainDependencies(project)

        assertEquals(
            listOf("first.jar", "test-maven-repository/org/example/shared/1.0/shared-1.0.jar", "second.jar"),
            model.classpathEntriesList.map { it.binary.artifactPath.relativePath },
        )
        // The file dependency comes first in resolution order, so the entry carries no
        // coordinates even though the module exposes the same file
        assertFalse(model.classpathEntriesList[1].binary.hasCoordinates())
        // The roots list holds exactly the roots the entries name: no known root without an
        // artifact enters it
        assertEquals(
            listOf(project.projectDir.toPath().toRealPath().invariantSeparatorsPathString),
            model.artifactRootsList,
        )
    }

    @Test
    fun `serves a file dependency at the filesystem root`() {
        val project = buildProjectWithJvm(preApplyCode = noDefaultStdlib) { }
        // The filesystem root of the project's own drive: a Windows path has no '/' root
        val filesystemRoot = project.projectDir.toPath().toAbsolutePath().root
        project.dependencies.add("implementation", project.files(filesystemRoot))
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveMainDependencies(project)

        val entry = model.classpathEntriesList.single { it.hasBinary() }
        assertEquals("", entry.binary.artifactPath.relativePath)
        assertEquals(filesystemRoot, Paths.get(model.artifactRootsList[entry.binary.artifactPath.rootIndex]))
    }

    @Test
    fun `serves a missing jar as an unresolved entry without coordinates`() {
        val project = buildProjectWithJvm(
            preApplyCode = noDefaultStdlib,
        ) { }
        // A module with metadata but a missing jar: its selection succeeds, its artifact does not
        project.publishModuleToTestRepository("org.example", "broken", "1.0", withJar = false)
        project.publishModuleToTestRepository("org.example", "library", "1.0")
        project.dependencies.add("implementation", "org.example:library:1.0")
        project.dependencies.add("implementation", "org.example:broken:1.0")
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveMainDependencies(project)

        assertEquals(
            "library",
            model.classpathEntriesList.single { it.hasBinary() && it.binary.hasCoordinates() }.binary.coordinates.module,
        )
        assertTrue(model.classpathEntriesList.none { it.hasBinary() && it.binary.coordinates.module == "broken" })
        val unresolved = model.unresolvedDependenciesList.single()
        assertFalse(unresolved.hasCoordinates())
        assertTrue(unresolved.failureMessage.isNotEmpty())
    }

    @Test
    fun `keeps unresolved dependencies beside the resolved entries`() {
        val project = buildProjectWithJvm(
            preApplyCode = noDefaultStdlib,
        ) { }
        val resolved = project.rootDir.resolve("resolved.jar").also { it.writeBytes(byteArrayOf()) }
        project.dependencies.add("implementation", project.files(resolved))
        // Four failing selections across three modules, so the sorted order covers groups,
        // modules and versions
        project.dependencies.add("implementation", "org.jetbrains.missing:absent:2.0")
        project.dependencies.add("implementation", "org.jetbrains.missing:absent:1.0")
        project.dependencies.add("implementation", "org.jetbrains.missing:b-module:0.1")
        project.dependencies.add("implementation", "com.example.missing:also-absent:2.0")
        project.evaluate()

        val model = KotlinImportModelProducer(project).serveMainDependencies(project)

        assertEquals(
            listOf(
                Triple("com.example.missing", "also-absent", "2.0"),
                Triple("org.jetbrains.missing", "absent", "1.0"),
                Triple("org.jetbrains.missing", "absent", "2.0"),
                Triple("org.jetbrains.missing", "b-module", "0.1"),
            ),
            model.unresolvedDependenciesList.map {
                Triple(it.coordinates.group, it.coordinates.module, it.coordinates.version)
            },
        )
        val unresolved = model.unresolvedDependenciesList.single {
            it.coordinates.module == "absent" && it.coordinates.version == "1.0"
        }
        assertTrue(unresolved.failureMessage.isNotEmpty())

        assertEquals(
            "resolved.jar",
            model.classpathEntriesList.single { it.hasBinary() }.binary.artifactPath.relativePath,
        )
    }

    @Test
    fun `answers unserved scopes, coverages and units with UNSUPPORTED_MODEL_PARAMS`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)
        val main = project.importModelUnits().singleNamed("main")

        fun parametersOf(
            scope: DependenciesModel.Scope,
            coverage: DependenciesModel.Coverage,
            unitId: String = main.id.value,
        ) = dependenciesParameters {
            compilationUnitId = compilationUnitId { value = unitId }
            this.scope = scope
            this.coverage = coverage
        }.toByteArray()

        val unsupported = listOf(
            parametersOf(
                DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN,
                DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL,
            ),
            parametersOf(
                DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME,
                DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL,
            ),
            parametersOf(DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE, DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL),
            parametersOf(
                DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
                DependenciesModel.Coverage.DEPENDENCY_COVERAGE_UNSPECIFIED,
            ),
            parametersOf(
                DependenciesModel.Scope.DEPENDENCY_SCOPE_UNSPECIFIED,
                DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL,
            ),
            parametersOf(
                DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
                DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL,
                unitId = ":|jvm|foreign",
            ),
        )
        unsupported.forEach { parameters ->
            assertEquals(
                Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
                producer.serveRequest(KotlinImportModelIds.DEPENDENCIES, parameters).errorType(),
            )
        }
    }

    @Test
    fun `answers absent, malformed, or empty dependencies parameters with UNKNOWN_MODEL_PARAMS`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.DEPENDENCIES, null).errorType(),
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.DEPENDENCIES, byteArrayOf(-1, -1, -1)).errorType(),
        )
        // Empty bytes answer like absent parameters
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            producer.serveRequest(KotlinImportModelIds.DEPENDENCIES, ByteArray(0)).errorType(),
        )
        // Valid bytes without a compilation unit id miss a required value: WRONG_MODEL_PARAMS
        assertEquals(
            Error.Type.ERROR_TYPE_WRONG_MODEL_PARAMS,
            producer.serveRequest(
                KotlinImportModelIds.DEPENDENCIES,
                dependenciesParameters {
                    compilationUnitId = compilationUnitId { value = "" }
                    scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
                    coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
                }.toByteArray(),
            ).errorType(),
        )
    }

    @Test
    fun `enumerates the compile, runtime and compiler-plugin scopes at full coverage for every unit`() {
        val project = buildProjectWithJvm { }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)
        val servedUnits = producer.serveRequest(KotlinImportModelIds.PROJECT_INFORMATION, null)
            .projectModel().compilationUnitIdsList.map { it.value }

        val requests = producer.enumerateRequests()
            .filter { it.modelId == KotlinImportModelIds.DEPENDENCIES }
            .map { DependenciesModel.Parameters.parseFrom(it.parameters!!) }

        assertEquals(
            servedUnits,
            requests.filter { it.scope == DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE }.map { it.compilationUnitId.value },
        )
        assertEquals(
            servedUnits,
            requests.filter { it.scope == DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME }.map { it.compilationUnitId.value },
        )
        assertEquals(
            servedUnits,
            requests.filter { it.scope == DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN }.map { it.compilationUnitId.value },
        )
        assertTrue(requests.all { it.coverage == DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL })
    }

    @Test
    fun `serves a project without a Kotlin plugin the empty base capabilities`() {
        val project = buildProject { } // no Kotlin plugin applied
        val producer = KotlinImportModelProducer(project)

        val base = producer.serveRequest(KotlinImportModelIds.BASE, null).baseModel()
        assertEquals(KotlinImportModelIds.BASE, base.id)
        assertVersionEquals(project.kotlinToolingVersion, base.pluginVersion)
        assertEquals(emptyList<BaseModel.Capability>(), base.capabilitiesList)
    }

    @Test
    fun `escapes compilation unit id components without collisions`() {
        // The root build carries no build-path component; included builds keep all four
        assertEquals(":generators|jvm|wasm", compilationUnitIdValue(":", ":generators", "jvm", "wasm"))
        assertEquals(
            ":included%7Cbuild|:app%25demo|jvm|test%7Cfixture",
            compilationUnitIdValue(":included|build", ":app%demo", "jvm", "test|fixture"),
        )
        assertNotEquals(
            compilationUnitIdValue("a|b", "c", "d", "e"),
            compilationUnitIdValue("a", "b", "c", "d|e"),
        )
    }

    @Test
    fun `producingTasksOf resolves the tasks wired into a directory set`() {
        val project = buildProjectWithJvm { }
        fun generator(name: String, output: String) = project.tasks.register(name) { task ->
            task.outputs.dir(project.layout.buildDirectory.dir(output))
        }

        val generated = project.objects.sourceDirectorySet("generated", "Generated")
        generated.srcDir(generator("generateFirst", "generated/first"))
        generated.srcDir(generator("generateSecond", "generated/second"))
        project.evaluate()

        val producingTasks = project.producingTasksOf(generated.buildDependencies)

        assertEquals(
            listOf(":generateFirst", ":generateSecond"),
            producingTasks?.map { it.path }?.sorted(),
        )
    }

    @Test
    fun `serves the producing tasks of source roots`() {
        val project = buildProjectWithJvm {
            fun generator(name: String, output: String) = tasks.register(name) { task ->
                task.outputs.dir(project.layout.buildDirectory.dir(output))
            }

            val generateFirst = generator("generateFirst", "generated/first")
            val generateSharedGenerated = generator("generateSharedGenerated", "generated/shared")
            val generateSharedSource = generator("generateSharedSource", "generated/shared")
            kotlinExtension.sourceSets.getByName("main").apply {
                generatedKotlin.apply {
                    srcDir(generateFirst)
                    srcDir(generateSharedGenerated)
                }
                kotlin.srcDir(generateSharedSource)
            }
        }
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertEquals(listOf(":generateFirst"), model.producingActionsOf("build/generated/first"))
        assertEquals(
            listOf(":generateSharedGenerated", ":generateSharedSource"),
            model.producingActionsOf("build/generated/shared"),
        )
    }

    @Test
    fun `no internal shape resolving answers null under isolated projects and the public call otherwise`() {
        val project = buildProjectWithJvm { }
        val wiredTask = project.tasks.register("wired").get()
        val plainDependency = TaskDependency { mutableSetOf(wiredTask) }

        assertNull(producingTasksOf(plainDependency, isolatedProjects = true))
        assertEquals(setOf(wiredTask), producingTasksOf(plainDependency, isolatedProjects = false))
    }

    @Test
    fun `a root another project's task produces keeps no actions`() {
        val project = buildProjectWithJvm { }
        val other = ProjectBuilder.builder().withName("other").withParent(project)
            .withProjectDir(project.projectDir.resolve("other").apply { mkdirs() }).build()
        val foreignGenerator = other.tasks.register("foreignGenerator") { task ->
            task.outputs.dir(other.layout.buildDirectory.dir("generated/foreign"))
        }
        val generatedKotlin = project.kotlinExtension.sourceSets.getByName("main").generatedKotlin
        generatedKotlin.srcDir(foreignGenerator)
        project.evaluate()
        val producer = KotlinImportModelProducer(project)

        val model = producer.serveMainCompilationUnit(project)

        assertContains(
            project.producingTasksOf(generatedKotlin.buildDependencies).orEmpty().map { it.path },
            ":other:foreignGenerator",
        )
        assertEquals(emptyList(), model.producingActionsOf("other/build/generated/foreign"))
    }
}

// The CRI flag defaults to !isCiBuild(), so the tests pin it explicitly
private fun buildProjectWithCompilerRefIndexPinned(enabled: Boolean) = buildProjectWithJvm(
    preApplyCode = {
        propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_GENERATE_COMPILER_REF_INDEX, enabled)
    },
)

// Nothing here resolves the default stdlib, so it would add a failed selection to every model
private val noDefaultStdlib: Project.() -> Unit = {
    propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_STDLIB_DEFAULT_DEPENDENCY, false)
}

// Publishes one module into a minimal maven repository under the root project's directory and registers
// that repository: no Gradle module metadata, so the jar resolves as the module's artifact and its
// coordinates reach the model
private fun Project.publishModuleToTestRepository(group: String, name: String, version: String, withJar: Boolean = true): File {
    val repositoryDir = rootProject.projectDir.resolve("test-maven-repository")
    val moduleDir = repositoryDir.resolve("${group.replace('.', '/')}/$name/$version")
    moduleDir.mkdirs()
    val jar = moduleDir.resolve("$name-$version.jar")
    if (withJar) jar.writeBytes(byteArrayOf())
    moduleDir.resolve("$name-$version.pom").writeText(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <project xmlns="http://maven.apache.org/POM/4.0.0">
          <modelVersion>4.0.0</modelVersion>
          <groupId>$group</groupId>
          <artifactId>$name</artifactId>
          <version>$version</version>
        </project>
        """.trimIndent(),
    )
    repositories.maven { repository -> repository.setUrl(repositoryDir) }
    return jar
}

private val pinnedCompilerVersion = KotlinToolingVersion(7, 8, 910, "Beta")

private fun List<ImportModelUnit>.singleNamed(name: String): ImportModelUnit = single { it.compilation.name == name }

private fun assertRootNotPure(project: Project, path: String) {
    val model = KotlinImportModelProducer(project).serveMainCompilationUnit(project)
    val root = model.sourceRootsList.single { it.path == path }
    assertEquals(SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE, root.kind)
    // hasIsPureKotlin, not the getter: an absent field also reads false
    assertTrue(root.hasIsPureKotlin())
    assertFalse(root.isPureKotlin)
}

// hasClassifier, not the getter: an unset field returns "" and would fail against a null classifier
private fun assertVersionEquals(expected: KotlinToolingVersion, actual: Version) {
    assertEquals(expected.major, actual.major)
    assertEquals(expected.minor, actual.minor)
    assertEquals(expected.patch, actual.patch)
    assertEquals(expected.classifier != null, actual.hasClassifier())
    expected.classifier?.let { assertEquals(it, actual.classifier) }
}

private fun KotlinImportModelProducer.serveCompilationUnit(project: Project, name: String): CompilationUnitModel =
    serveRequest(
        KotlinImportModelIds.COMPILATION_UNIT,
        compilationUnitRequestParameters(project.importModelUnits().singleNamed(name)),
    ).compilationUnitModel()

private fun KotlinImportModelProducer.serveMainCompilationUnit(project: Project): CompilationUnitModel =
    serveCompilationUnit(project, "main")

private fun KotlinImportModelProducer.serveDependencies(
    unit: ImportModelUnit,
    scope: DependenciesModel.Scope,
): DependenciesModel = serveRequest(
    KotlinImportModelIds.DEPENDENCIES,
    dependenciesRequestParameters(unit, scope),
).dependenciesModel()

private fun KotlinImportModelProducer.serveMainDependencies(project: Project): DependenciesModel =
    serveDependencies(
        project.importModelUnits().singleNamed("main"),
        DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
    )

private fun CompilationUnitModel.kindOf(path: String): SourceRoot.Kind =
    sourceRootsList.single { it.path == path }.kind

private fun CompilationUnitModel.producingActionsOf(path: String): List<String> =
    sourceRootsList.single { it.path == path }.producingActionsList.map { it.gradleAction.taskPath }

private fun ByteArray.errorType(): Error.Type = Result.parseFrom(this).error.errorType

private fun ByteArray.baseModel(): BaseModel = Result.parseFrom(this).model.unpack(BaseModel::class.java)

private fun ByteArray.projectModel(): ProjectModel = Result.parseFrom(this).model.unpack(ProjectModel::class.java)

private fun ByteArray.compilationUnitModel(): CompilationUnitModel =
    Result.parseFrom(this).model.unpack(CompilationUnitModel::class.java)

private fun ByteArray.dependenciesModel(): DependenciesModel =
    Result.parseFrom(this).model.unpack(DependenciesModel::class.java)

private fun DependenciesModel.sortedBinaryRelativePaths(): List<String> =
    classpathEntriesList.filter { it.hasBinary() }.map { it.binary.artifactPath.relativePath }.sorted()

private fun DependenciesModel.artifactFileOf(entry: DependenciesModel.ClasspathEntry): String {
    val path = when {
        entry.hasBinary() -> entry.binary.artifactPath
        entry.hasProject() -> entry.project.artifactPath
        else -> error("Classpath entry without binary or project provenance: $entry")
    }
    return Paths.get(artifactRootsList[path.rootIndex], path.relativePath).toString()
}
