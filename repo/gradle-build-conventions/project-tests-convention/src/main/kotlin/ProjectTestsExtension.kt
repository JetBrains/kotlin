/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.file.Directory
import org.gradle.api.project.IsolatedProject
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.ClasspathNormalizer
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.build.project.tests.CollectTestDataTask
import java.io.File

@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Unless your tests use the compiler distribution directly, consider depending on individual dist artifacts"
)
@Target(AnnotationTarget.FUNCTION)
annotation class KotlinCompilerDistUsage

abstract class ProjectTestsExtension(val project: Project) {
    abstract val allowFlaky: Property<Boolean>

    // -------------------- dependencies for runtime of tests --------------------

    fun withJvmStdlibAndReflect() {
        project.tasks.withType(Test::class.java).configureEach { withJvmStdlibAndReflect() }
    }

    fun withJvmStdlibSources() {
        project.tasks.withType(Test::class.java).configureEach { withJvmStdlibSources() }
    }

    fun withStdlibCommon() {
        project.tasks.withType(Test::class.java).configureEach { withStdlibCommon() }
    }

    fun withScriptRuntime() {
        project.tasks.withType(Test::class.java).configureEach { withScriptRuntime() }
    }

    fun withTestJar() {
        project.tasks.withType(Test::class.java).configureEach { withTestJar() }
    }

    fun withAnnotations() {
        project.tasks.withType(Test::class.java).configureEach { withAnnotations() }
    }

    fun withStdlibWeb() {
        project.tasks.withType(Test::class.java).configureEach { withStdlibWeb() }
    }

    fun withJsRuntime() {
        project.tasks.withType(Test::class.java).configureEach { withJsRuntime() }
    }

    fun withWasmRuntime() {
        project.tasks.withType(Test::class.java).configureEach { withWasmRuntime() }
    }

    fun withScriptingPlugin() {
        project.tasks.withType(Test::class.java).configureEach { withScriptingPlugin() }
    }

    fun withTestScriptDefinition() {
        project.tasks.withType(Test::class.java).configureEach { withTestScriptDefinition() }
    }

    fun withScriptingTestsRuntime() {
        project.tasks.withType(Test::class.java).configureEach { withScriptingTestsRuntime() }
    }

    @KotlinCompilerDistUsage
    fun withDist() {
        project.tasks.withType(Test::class.java).configureEach { withDist() }
    }

    fun withMockJdkRuntime() {
        project.tasks.withType(Test::class.java).configureEach { withMockJdkRuntime() }
    }

    fun withMockJDKModifiedRuntime() {
        project.tasks.withType(Test::class.java).configureEach { withMockJDKModifiedRuntime() }
    }

    fun withMockJdkAnnotationsJar() {
        project.tasks.withType(Test::class.java).configureEach { withMockJdkAnnotationsJar() }
    }

    fun withThirdPartyAnnotations() {
        project.tasks.withType(Test::class.java).configureEach { withThirdPartyAnnotations() }
    }

    fun withThirdPartyJava8Annotations() {
        project.tasks.withType(Test::class.java).configureEach { withThirdPartyJava8Annotations() }
    }

    fun withThirdPartyJava9Annotations() {
        project.tasks.withType(Test::class.java).configureEach { withThirdPartyJava9Annotations() }
    }

    fun withThirdPartyJsr305() {
        project.tasks.withType(Test::class.java).configureEach { withThirdPartyJsr305() }
    }

    fun withPluginSandboxAnnotations() {
        project.tasks.withType(Test::class.java).configureEach { withPluginSandboxAnnotations() }
    }

    fun withPluginSandboxJar() {
        project.tasks.withType(Test::class.java).configureEach { withPluginSandboxJar() }
    }

    fun withLombokCompilerPluginJar() {
        project.tasks.withType(Test::class.java).configureEach { withLombokCompilerPluginJar() }
    }

    fun withAllOpenCompilerPluginJar() {
        project.tasks.withType(Test::class.java).configureEach { withAllOpenCompilerPluginJar() }
    }

    fun withNoArgCompilerPluginJar() {
        project.tasks.withType(Test::class.java).configureEach { withNoArgCompilerPluginJar() }
    }

    fun withMainKtsJar() {
        project.tasks.withType(Test::class.java).configureEach { withMainKtsJar() }
    }

    // -------------------- testData configuration --------------------

    internal abstract val testDataFiles: ListProperty<Directory>

    /** The test data directories declared with [testData]: the tests of the module read no other test data. */
    val declaredTestData: Provider<List<Directory>>
        get() = testDataFiles

    internal val testDataMap: MutableMap<String, String> = mutableMapOf()

    fun testData(isolatedProject: IsolatedProject, relativePath: String) {
        val testDataDirectory = isolatedProject.projectDirectory.dir(relativePath)
        testDataFiles.add(testDataDirectory)
        testDataMap[testDataDirectory.asFile.relativeTo(project.rootDir).path.toSystemIndependentPath()] =
            testDataDirectory.asFile.canonicalPath.toSystemIndependentPath()
    }

    // -------------------- test task definitions --------------------

    fun testTask(
        javaLauncher: JdkMajorVersion = DEFAULT_JAVA_LAUNCHER_FOR_TESTS,
        maxHeapSize: Size = testDefaultMaxHeapSize,
        minHeapSize: Size = testDefaultMinHeapSize,
        maxMetaspaceSize: Size = testDefaultMaxMetaspaceSize,
        reservedCodeCacheSize: Size = testDefaultReservedCodeCacheSize,
        garbageCollector: GarbageCollector? = testDefaultGC,
        defineJDKEnvVariables: List<JdkMajorVersion> = emptyList(),
        enableGroupingTestEngine: Boolean = false,
        body: Test.() -> Unit = {},
    ): TaskProvider<Test> {
        @Suppress("UNCHECKED_CAST")
        return testTask(
            taskName = "test",
            javaLauncher,
            maxHeapSize,
            minHeapSize,
            maxMetaspaceSize,
            reservedCodeCacheSize,
            garbageCollector,
            defineJDKEnvVariables,
            enableGroupingTestEngine,
            skipInLocalBuild = false,
            body = body,
        ) as TaskProvider<Test>
    }

    /**
     * Registers the test task [taskName].
     *
     * [mirroredByTestDataManager] makes it the task whose configuration the tasks of the `test-data-manager` plugin reuse
     * to run the managed tests of the module.
     * At most one task of a project can be mirrored.
     */
    fun testTask(
        taskName: String,
        javaLauncher: JdkMajorVersion = DEFAULT_JAVA_LAUNCHER_FOR_TESTS,
        maxHeapSize: Size = testDefaultMaxHeapSize,
        minHeapSize: Size = testDefaultMinHeapSize,
        maxMetaspaceSize: Size = testDefaultMaxMetaspaceSize,
        reservedCodeCacheSize: Size = testDefaultReservedCodeCacheSize,
        garbageCollector: GarbageCollector? = testDefaultGC,
        defineJDKEnvVariables: List<JdkMajorVersion> = emptyList(),
        enableGroupingTestEngine: Boolean = false,
        skipInLocalBuild: Boolean,
        mirroredByTestDataManager: Boolean = taskName == "test",
        body: Test.() -> Unit = {},
    ): TaskProvider<out Task> {
        if (skipInLocalBuild && !project.kotlinBuildProperties.isTeamcityBuild.get()) {
            return project.tasks.register(taskName)
        }

        if (enableGroupingTestEngine) {
            project.dependencies {
                add(
                    configurationName = "testRuntimeOnly",
                    dependencyNotation = testFixtures(project(":compiler:test-infrastructure:grouping-test-engine")),
                )
            }
        }
        return project.createGeneralTestTask(
            taskName,
            javaLauncher,
            maxHeapSize,
            minHeapSize,
            maxMetaspaceSize,
            reservedCodeCacheSize,
            garbageCollector,
            defineJDKEnvVariables,
            mirroredByTestDataManager,
        ) {
            useJUnitPlatform()
            body()
        }
    }

    /**
     * [doNotSetFixturesSourceSetDependency] exits only for a migration period and used in projects which are not migrated to `testFixtures` yet.
     * Please don't use set it to `true` for new generator tasks.
     */
    fun testGenerator(
        fqName: String,
        taskName: String = "generateTests",
        doNotSetFixturesSourceSetDependency: Boolean = false,
        generateTestsInBuildDirectory: Boolean = false,
        excludeFromAggregateGeneratorTask: Boolean = false,
        skipCollectDataTask: Boolean = false,
        configureTestDataCollection: CollectTestDataTask.() -> Unit = {},
        configure: JavaExec.() -> Unit = {},
    ) {
        val fixturesSourceSet = if (doNotSetFixturesSourceSetDependency) {
            null
        } else {
            project.sourceSets.named("testFixtures").get()
        }
        val generationPath = when (generateTestsInBuildDirectory) {
            false -> project.layout.projectDirectory.dir("tests-gen")
            true -> project.layout.buildDirectory.dir("tests-gen").get()
        }
        val generatorTask = project.generator(
            taskName = taskName,
            fqName = fqName,
            sourceSet = fixturesSourceSet ?: project.testSourceSet,
            registerInAggregateGenerateSources = !generateTestsInBuildDirectory && !excludeFromAggregateGeneratorTask,
            inputKind = when (doNotSetFixturesSourceSetDependency) {
                true -> GeneratorInputKind.RuntimeClasspath
                false -> GeneratorInputKind.SourceSetJar
            }
        ) {
            this.args = buildList {
                add(generationPath.asFile.absolutePath)
                if (generateTestsInBuildDirectory) {
                    add("allowGenerationOnTeamCity")
                    add("skipTestAllFilesCheck")
                }
            }
            if (generateTestsInBuildDirectory) {
                this.outputs.dir(generationPath).withPropertyName("generatedTests")
                doFirst {
                    // We need to delete previously generated tests to handle
                    // the case when the generated runner was removed from the generation
                    generationPath.asFile.deleteRecursively()
                }
            }
            configure()
        }
        if (fixturesSourceSet != null) {
            // The fixtures jar holds only this project's generator, not the shared generator code it calls
            val sharedGeneratorClasspath = project.configurations
                .getByName(fixturesSourceSet.runtimeClasspathConfigurationName)
                .incoming
                .artifactView {
                    componentFilter { it is ProjectComponentIdentifier && it.projectPath in SHARED_GENERATOR_PROJECT_PATHS }
                }
                .files
            generatorTask.configure {
                inputs.files(sharedGeneratorClasspath)
                    .withPropertyName("sharedGeneratorClasspath")
                    .withNormalizer(ClasspathNormalizer::class.java)
            }
        }
        if (generateTestsInBuildDirectory) {
            project.sourceSets.named(SourceSet.TEST_SOURCE_SET_NAME) {
                generatedDir(project, generatorTask.map { generationPath })
            }
            if (!skipCollectDataTask) {
                configureCollectTestDataTask(generatorTask, configureTestDataCollection)
            }
            compileGeneratedTestsOnlyWithJava(generationPath.asFile, generatorTask.map { generationPath })
        }
    }

    /**
     * Kotlin test sources don't refer to the generated runners, but the Kotlin compilation takes all Java sources of its source set
     * as inputs. It would be rerun whenever the runners change, i.e., whenever test data is added or removed.
     *
     * So the runners are excluded from the Java sources of the source set, which the Kotlin compilation takes them from,
     * and passed to the Java compilation directly. The directory stays a source directory of the source set for the IDE.
     */
    private fun compileGeneratedTestsOnlyWithJava(generationDir: File, generationRoot: Provider<Directory>) {
        project.sourceSets.named(SourceSet.TEST_SOURCE_SET_NAME) {
            java.exclude { it.file.startsWith(generationDir) }
        }
        project.tasks.named<JavaCompile>("compileTestJava") {
            source(generationRoot)
        }
    }

    private fun configureCollectTestDataTask(generatorTask: TaskProvider<out Task>, configure: CollectTestDataTask.() -> Unit) {
        val collectTestDataTask = project.tasks.register<CollectTestDataTask>("collectTestData") {
            projectName.set(project.name)
            rootDirPath.set(project.rootDir.absolutePath)
            targetFile.set(project.layout.buildDirectory.file("testDataInfo/testDataFilesList.txt"))
            testDataFiles.set(this@ProjectTestsExtension.testDataFiles)
            filePatterns.set(listOf("**/*.kt", "**/*.kts", "**/*.kt.can-freeze-ide"))
            configure()
        }
        generatorTask.configure {
            inputs.file(collectTestDataTask.map { it.targetFile })
                .withPropertyName("testDataFilesList")
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }

    private fun String.toSystemIndependentPath(): String = replace('\\', '/')

    private companion object {
        val SHARED_GENERATOR_PROJECT_PATHS = setOf(":generators", ":generators:test-generator")
    }
}
