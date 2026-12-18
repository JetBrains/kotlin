/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.other

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoots
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.useFir
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.script.loadScriptingPlugin
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.PsiScriptAnnotationsCollector
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptDiagnosticsMessageCollector
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.createCompilationContextFromEnvironment
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.getScriptKtFile
import org.jetbrains.kotlin.scripting.resolve.InvalidScriptResolverAnnotation
import org.jetbrains.kotlin.scripting.test.TestDisposable
import org.jetbrains.kotlin.scripting.test.definitions.TestAnnotation
import org.jetbrains.kotlin.scripting.test.definitions.testAnnotationConstOption
import org.jetbrains.kotlin.scripting.test.updateWithBaseCompilerArguments
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestJdkKind
import org.jetbrains.kotlin.test.testFramework.RunAll
import java.io.File
import java.io.IOException
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.with
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.*
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.util.classpathFromClass
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

private const val testDataPath = "plugins/scripting/scripting-tests/testData/definitions/constructAnnotations"

@Target(AnnotationTarget.FILE)
@Retention(AnnotationRetention.SOURCE)
annotation class OtherTestAnnotation

/**
 * Covers the host-facing behaviour of the PSI-based annotation collecting (used by the legacy refinement entry points): the classpath
 * of the annotation resolution and skipping the scripts without the accepted annotations.
 */
class PsiScriptAnnotationsCollectorTest {
    private val testRootDisposable: Disposable = TestDisposable("${PsiScriptAnnotationsCollectorTest::class.simpleName}.testRootDisposable")

    @AfterTest
    fun tearDown() {
        RunAll(
            { Disposer.dispose(testRootDisposable) },
        )
    }

    private val baseConfiguration = ScriptCompilationConfiguration {
        defaultImports(TestAnnotation::class)
        refineConfiguration {
            onAnnotations(TestAnnotation::class) {
                it.compilationConfiguration.asSuccess()
            }
        }
    }

    @Test
    fun testAnnotationClassesAreResolvedWithRegularClasspath() {
        val environment = createEnvironment()
        // the annotations are resolved against the classpath of the regular compilation, which is expected to contain the annotation
        val collector = PsiScriptAnnotationsCollector { classpathFromClass(TestAnnotation::class).orEmpty() }
        val configurationWithMissingDependency = ScriptCompilationConfiguration(baseConfiguration) {
            dependencies(JvmDependency(File("someDependency.jar")))
        }
        collector.collect(environment, "SimpleTestAnnotation.kts", baseConfiguration)
        collector.collect(environment, "TestAnnotationEmptyVarArg.kts", baseConfiguration)
        collector.collect(environment, "SimpleTestAnnotation.kts", configurationWithMissingDependency)
    }

    @Test
    fun testAnnotationClassesAreResolvedWithNonNormalizedClasspath() {
        val environment = createEnvironment()
        // the same roots spelled differently, e.g. as the classpath could be passed by a build system
        val regularClasspath = classpathFromClass(TestAnnotation::class).orEmpty().map { entry ->
            val parent = entry.absoluteFile.parentFile
            File(parent, "..${File.separator}${parent.name}${File.separator}.${File.separator}${entry.name}")
        }
        PsiScriptAnnotationsCollector { regularClasspath }.collect(environment, "SimpleTestAnnotation.kts", baseConfiguration)
    }

    @Test
    fun testAnnotationClassesAreResolvedWithRelativeClasspath() {
        val environment = createEnvironment()
        val workingDirectory = File("").absoluteFile.toPath()
        val relativeClasspath = try {
            classpathFromClass(TestAnnotation::class).orEmpty().map { entry ->
                File(workingDirectory.relativize(entry.absoluteFile.toPath()).toString())
            }
        } catch (_: IllegalArgumentException) {
            return // no relative path to another drive (Windows)
        }
        PsiScriptAnnotationsCollector { relativeClasspath }.collect(environment, "SimpleTestAnnotation.kts", baseConfiguration)
    }

    @Test
    fun testAnnotationClassesAreResolvedWithSymlinkedClasspath() {
        val environment = createEnvironment()
        // The links point to copies of the classpath entries: the roots opened through the links stay cached process-wide, and
        // deleting links to the original entries would make the later tests of this class find no annotation through those entries.
        val workDirectory = Files.createTempDirectory("scriptClasspathLinks").toFile()
        try {
            val symlinkedClasspath = try {
                classpathFromClass(TestAnnotation::class).orEmpty().mapIndexed { index, entry ->
                    val copy = File(workDirectory, "copy$index${File.separator}${entry.name}")
                    entry.copyRecursively(copy)
                    Files.createSymbolicLink(File(workDirectory, "$index-${entry.name}").toPath(), copy.toPath()).toFile()
                }
            } catch (_: IOException) {
                return // symbolic links are not supported here
            } catch (_: UnsupportedOperationException) {
                return
            }
            PsiScriptAnnotationsCollector { symlinkedClasspath }.collect(environment, "SimpleTestAnnotation.kts", baseConfiguration)
        } finally {
            workDirectory.deleteRecursively()
        }
    }

    @Test
    @OptIn(CoreEnvironmentDeprecation::class)
    fun testAnnotationClassesAreResolvedFromNioJarWithoutVirtualFile() {
        val environment = createEnvironment()
        val tempDirectory = Files.createTempDirectory("scriptAnnotationClasspath")
        val annotationJar = createAnnotationJar(tempDirectory.toFile())
        val annotationClassLoader = annotationClassLoader(annotationJar)
        val fastJarFileSystem = checkNotNull(KotlinCoreApplicationEnvironment.instance?.fastJarFileSystem)
        try {
            assertSame(fastJarFileSystem, environment.projectEnvironment.jarFileSystem)
            assertFalse(fastJarFileSystem.hasHandler(annotationJar))
            val hostConfiguration = defaultJvmScriptingHostConfiguration.with {
                jvm { baseClassLoader(annotationClassLoader) }
            }
            val annotationClass = annotationClassLoader.loadClass(TestAnnotation::class.java.name)
            // the VFS fallback of the collector reads the roots through the JAR file system of the VirtualFileManager, which is not
            // the project's FastJarFileSystem and cannot be asked about its handlers, so the roots it opens are observed through the
            // root lookup of the collector
            val rootsOpenedThroughVfs = mutableListOf<Path>()
            val collector = PsiScriptAnnotationsCollector(
                findRootFile = { path, find ->
                    rootsOpenedThroughVfs.add(path)
                    find()
                },
            ) { listOf(annotationJar.toFile()) }
            val annotations = collector.collectAnnotations(
                scriptFile(environment, "SimpleTestAnnotation.kts"), baseConfiguration, hostConfiguration
            ).valueOrThrow()

            assertCollectedAnnotations(annotations, annotationClass)
            assertFalse(fastJarFileSystem.hasHandler(annotationJar))

            // the constant is resolved from the file facade of ConstructAnnotationTest.kt, through the package-part mapping of the jar
            val constAnnotations = collector.collectAnnotations(
                scriptFile(environment, "TestAnnotationWithConstArgument.kts"), baseConfiguration, hostConfiguration
            ).valueOrThrow()
            val constAnnotation = assertCollectedAnnotations(constAnnotations, annotationClass).single()
            val options = annotationClass.getMethod("options").invoke(constAnnotation) as Array<*>
            assertEquals(listOf(testAnnotationConstOption), options.toList())
            assertEquals(emptyList<Path>(), rootsOpenedThroughVfs, "the classpath roots are not expected to be opened through the VFS")
        } finally {
            annotationClassLoader.close()
            tempDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun testAnnotationClassesAreResolvedWithoutDeclaredClasspath() {
        val environment = createEnvironment()
        PsiScriptAnnotationsCollector().collect(environment, "SimpleTestAnnotation.kts", baseConfiguration)
    }

    @Test
    fun testNothingIsCreatedWithoutAcceptedAnnotations() {
        val environment = createEnvironment()
        val configuration = ScriptCompilationConfiguration {
            refineConfiguration {
                onAnnotations(OtherTestAnnotation::class) {
                    it.compilationConfiguration.asSuccess()
                }
            }
        }
        var classpathRequested = false
        val collector = PsiScriptAnnotationsCollector {
            classpathRequested = true
            emptyList()
        }
        val annotations = collector.collectAnnotations(
            scriptFile(environment, "SimpleTestAnnotation.kts"), configuration, defaultJvmScriptingHostConfiguration
        ).valueOrThrow()
        assertNull(annotations[ScriptCollectedData.collectedAnnotations])
        assertFalse(classpathRequested, "the classpath is not expected to be requested")
    }

    private fun PsiScriptAnnotationsCollector.collect(
        environment: KotlinCoreEnvironment, fileName: String, configuration: ScriptCompilationConfiguration,
    ) {
        val annotations =
            collectAnnotations(scriptFile(environment, fileName), configuration, defaultJvmScriptingHostConfiguration).valueOrThrow()
        assertEquals(1, annotations[ScriptCollectedData.collectedAnnotations]?.count { it.annotation is TestAnnotation })
    }

    private fun assertCollectedAnnotations(annotations: ScriptCollectedData, annotationClass: Class<*>): List<Annotation> {
        val collectedAnnotations = annotations[ScriptCollectedData.collectedAnnotations].orEmpty()
        assertEquals(
            1,
            collectedAnnotations.count { annotationClass.isInstance(it.annotation) },
            "collected annotations: ${collectedAnnotations.joinToString { annotation ->
                (annotation.annotation as? InvalidScriptResolverAnnotation)?.let { "invalid ${it.name}: ${it.error?.message}" }
                    ?: "${annotation.annotation.javaClass.name}: ${annotation.annotation}"
            }}",
        )
        return collectedAnnotations.map { it.annotation }.filter { annotationClass.isInstance(it) }
    }

    private fun scriptFile(environment: KotlinCoreEnvironment, fileName: String): KtFile {
        val file = ForTestCompileRuntime.transformTestDataPath(testDataPath + File.separator + fileName)
        val messageCollector = ScriptDiagnosticsMessageCollector(null)
        @Suppress("DEPRECATION")
        val context = createCompilationContextFromEnvironment(baseConfiguration, environment, messageCollector)
        return getScriptKtFile(file.toScriptSource(), baseConfiguration, context.environment.project, messageCollector).valueOrThrow()
    }

    private fun createEnvironment(): KotlinCoreEnvironment {
        val compilerConfiguration = KotlinTestUtils.newConfiguration(ConfigurationKind.NO_KOTLIN_REFLECT, TestJdkKind.MOCK_JDK).apply {
            useFir = true
            updateWithBaseCompilerArguments()
            // as in a real compilation, the annotation classes are on the compilation classpath
            addJvmClasspathRoots(classpathFromClass(TestAnnotation::class).orEmpty())
            loadScriptingPlugin(this, testRootDisposable)
        }
        @OptIn(CoreEnvironmentDeprecation::class)
        return KotlinCoreEnvironment.create(testRootDisposable, compilerConfiguration)
    }

    private fun createAnnotationJar(directory: File): java.nio.file.Path {
        val classpathEntry = classpathFromClass(TestAnnotation::class).orEmpty().first()
        val annotationClassEntry = TestAnnotation::class.java.name.replace('.', '/') + ".class"
        // the file facade of ConstructAnnotationTest.kt, which declares the constant used as an annotation argument by the scripts
        val constFacadeClassEntry = "org/jetbrains/kotlin/scripting/test/definitions/ConstructAnnotationTestKt.class"
        val moduleMappingEntries = if (classpathEntry.isDirectory) {
            File(classpathEntry, "META-INF").listFiles { file -> file.name.endsWith(".kotlin_module") }.orEmpty()
                .map { it.name to it.readBytes() }
        } else {
            JarFile(classpathEntry).use { jarFile ->
                jarFile.entries().asSequence().filter { it.name.startsWith("META-INF/") && it.name.endsWith(".kotlin_module") }
                    .map { it.name.removePrefix("META-INF/") to jarFile.getInputStream(it).use { input -> input.readBytes() } }
                    .toList()
            }
        }
        val jar = File(directory, "annotations.jar").toPath()
        ZipOutputStream(Files.newOutputStream(jar)).use { output ->
            for (classEntry in listOf(annotationClassEntry, constFacadeClassEntry)) {
                output.putNextEntry(ZipEntry(classEntry))
                TestAnnotation::class.java.getResourceAsStream("/$classEntry")!!.use { input -> output.write(input.readBytes()) }
                output.closeEntry()
            }
            for ([fileName, contents] in moduleMappingEntries) {
                output.putNextEntry(ZipEntry("META-INF/$fileName"))
                output.write(contents)
                output.closeEntry()
            }
        }
        return jar
    }

    private fun annotationClassLoader(jar: java.nio.file.Path): URLClassLoader {
        val annotationClassName = TestAnnotation::class.java.name
        val parentClassLoader = TestAnnotation::class.java.classLoader
        return object : URLClassLoader(arrayOf(jar.toUri().toURL()), null) {
            override fun loadClass(name: String, resolve: Boolean): Class<*> {
                if (name != annotationClassName) return parentClassLoader.loadClass(name)
                synchronized(getClassLoadingLock(name)) {
                    val loadedClass = findLoadedClass(name)
                        ?: try {
                            findClass(name)
                        } catch (_: ClassNotFoundException) {
                            super.loadClass(name, false)
                        }
                    if (resolve) resolveClass(loadedClass)
                    return loadedClass
                }
            }
        }
    }
}
