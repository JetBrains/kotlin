/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.io.readProperties
import org.jetbrains.kotlin.io.writeProperties
import org.jetbrains.kotlin.isDefaultNativeHome
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.TargetDescription
import org.jetbrains.kotlin.konan.target.TargetWithSanitizer
import org.jetbrains.kotlin.konan.target.withSanitizer
import org.jetbrains.kotlin.platformManager
import org.jetbrains.kotlin.resolveLlvmUtility
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile
import javax.inject.Inject

/** Builds an SDK for `NativeCustomSdk` from the [sources] in the directory of its description. */
@DisableCachingByDefault(because = "The SDK can use an external toolchain and sysroot.")
abstract class AssembleCustomSdk @Inject constructor(
        private val fileOperations: FileSystemOperations,
        private val execOperations: ExecOperations,
) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal("Tracked as sources")
    abstract val sourceDirectory: DirectoryProperty

    /** Toolchain and sysroot directories outside [sourceDirectory]. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val externalInputs: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val runtimeModules: ConfigurableFileCollection

    /** The part of the SDK manifest that comes from its description. */
    @get:Input
    abstract val manifest: MapProperty<String, String>

    @get:Input
    abstract val sourceRevision: MapProperty<String, String>

    @get:Internal("Tracked as compilerInputs and compilerClasspath")
    abstract val distributionRoot: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val compilerInputs: ConfigurableFileCollection

    @get:Classpath
    abstract val compilerClasspath: ConfigurableFileCollection

    @get:Input
    @get:Optional
    abstract val konanDataDir: Property<String>

    @get:Internal("A tool that doesn't affect the SDK")
    abstract val llvmNm: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    private fun source(path: String): File = sourceDirectory.get().asFile.resolve(path)

    @TaskAction
    fun assemble() {
        val output = outputDirectory.get().asFile
        require(output.list().isNullOrEmpty() || output.resolve("manifest.properties").isFile) {
            "The output directory '$output' is not empty and does not contain a Kotlin/Native SDK."
        }
        // Keep the previous SDK if this build fails.
        val sdk = temporaryDir.resolve("sdk")
        fileOperations.sync {
            into(sdk)
            from(runtimeModules) { into("runtime") }
            from(source("files")) { into("files") }
        }
        checkPortingServices(sdk.resolve("runtime"))
        manifest.get()["compilerExtension"]?.let { compileExtension(it, sdk.resolve("compiler-extension.jar")) }
        writeManifest(sdk)
        buildLibraries(sdk)
        fileOperations.sync {
            from(sdk)
            into(output)
        }
        logger.lifecycle("Built Kotlin/Native SDK at $output")
    }

    /** Reports functions that a port doesn't implement here rather than when linking the first program. */
    private fun checkPortingServices(runtime: File) {
        fun symbols(option: String): Set<String> {
            val output = ByteArrayOutputStream()
            execOperations.exec {
                commandLine(llvmNm.get(), "-C", "-g", "-j", option)
                args(runtime.listFiles().orEmpty().toList())
                standardOutput = output
            }
            return output.toString(Charsets.UTF_8).lines().filterTo(sortedSetOf()) { "kotlin::porting::" in it }
        }

        val missing = symbols("--undefined-only") - symbols("--defined-only")
        require(missing.isEmpty()) {
            "The services in 'port' don't implement these functions from 'runtime/src/main/cpp/porting':\n${missing.joinToString("\n")}"
        }
    }

    private fun compileExtension(className: String, jar: File) {
        execOperations.javaexec {
            classpath(compilerClasspath)
            mainClass.set("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler")
            args("-no-stdlib", "-no-reflect", "-classpath", compilerClasspath.asPath, "-d", jar, source("extensions"))
        }
        ZipFile(jar).use {
            requireNotNull(it.getEntry("${className.replace('.', '/')}.class")) { "Missing compiler extension '$className' in 'extensions'." }
        }
    }

    private fun writeManifest(sdk: File) {
        val distribution = NativeDistribution(distributionRoot.get())
        val marker = distribution.compilerRevision.asFile
        val compiler = if (marker.isFile) marker.toPath().readProperties() else Properties()
        val checkout = sourceRevision.get()
        val revision = checkout.getValue("revision")
        val reason = checkout["reason"] ?: "The Kotlin/Native distribution has a different revision or local changes."
                .takeUnless { compiler.getProperty("clean") == "true" && compiler.getProperty("revision") == revision }
        val properties = Properties().apply {
            putAll(manifest.get())
            // The same as NativeCustomSdk.FORMAT_VERSION, which can be older here, in the bootstrap version of native-utils.
            setProperty("formatVersion", "1")
            setProperty("revision", revision)
            setProperty("interfaceFingerprint", interfaceFingerprint())
            if (reason == null) {
                setProperty("mode", "release")
            } else {
                logger.lifecycle("$reason The SDK will only work with this distribution.")
                setProperty("mode", "local")
                setProperty("compilerFingerprint", distribution.compilerFingerprint.asFile.readText().trim())
            }
        }
        sdk.resolve("manifest.properties").toPath().writeProperties(properties)
    }

    /**
     * Changes together with everything that a library can use from the SDK. Then the SDK may need another ABI version.
     * It doesn't cover an external sysroot, because such an SDK only works on one machine.
     */
    private fun interfaceFingerprint(): String = SdkDigest().apply {
        for (key in listOf("targetTriple", "targetSysRoot", "clangDriverFlags")) field(manifest.get()["konan.$key"].orEmpty())
        directory("files", source("files")) { "include" in it.split('/') }
        directory("defs", source("defs"))
        directory("providers", source("providers"))
    }.finish()

    private fun buildLibraries(sdk: File) {
        fun run(tool: String, vararg arguments: String) {
            execOperations.exec {
                workingDir(sourceDirectory)
                commandLine(NativeDistribution(distributionRoot.get()).runKonan.asFile, tool, *arguments)
                konanDataDir.orNull?.let { environment("KONAN_DATA_DIR", it) }
            }
        }

        val libraries = sdk.resolve("platformLibs").apply { mkdirs() }
        val defs = source("defs")
        if (defs.isDirectory) {
            run("generatePlatformLibraries",
                    "-target", manifest.get().getValue("id"), "-Xcustom-sdk", sdk.path,
                    "-input-directory", defs.path, "-output-directory", libraries.path)
        }
        // Implementations of @DefinedInSdk functions can use the platform libraries.
        for (provider in source("providers").listFiles().orEmpty().filter { it.isDirectory }.sorted()) {
            val name = "org.jetbrains.kotlin.native.platform.${provider.name}"
            val library = libraries.resolve(name)
            check(!library.exists()) { "The SDK defines the library '${provider.name}' in both 'defs' and 'providers'." }
            run("konanc", "-Xcustom-sdk=$sdk", "-produce", "library", "-nopack",
                    "-module-name", provider.name, "-o", library.path, provider.path)
        }
    }
}

fun Project.registerCustomSdkAssembly() {
    tasks.register("printTargetDescription") {
        description = "Prints the properties of -PcustomSdk.target=<target> for the description of a new Kotlin/Native SDK."
        val platforms = platformManager
        val target = providers.gradleProperty("customSdk.target")
        doLast {
            val name = target.orNull ?: throw GradleException("Specify '-PcustomSdk.target=<target>' to print its description.")
            println(platforms.describeTarget(platforms.targetByName(name)))
        }
    }

    val name = "assembleCustomSdk"
    val sdk = customSdkDescription()
    if (sdk == null) {
        tasks.register(name) {
            doLast { throw GradleException("Specify '-PcustomSdk.description=<path to target.json>' to build a Kotlin/Native SDK.") }
        }
        return
    }
    val runtime = configurations.getByName("runtimeBitcode").incoming.artifactView {
        attributes { attribute(TargetWithSanitizer.TARGET_ATTRIBUTE, sdk.target.target.withSanitizer()) }
    }.files
    val distribution = nativeDistribution
    val buildDistribution = isDefaultNativeHome
    tasks.register<AssembleCustomSdk>(name) {
        group = "build"
        description = "Builds a Kotlin/Native SDK from -PcustomSdk.description=<path to target.json>."
        if (buildDistribution) dependsOn("distCompiler", "distStdlib")
        sourceDirectory.set(sdk.directory)
        sources.from(fileTree(sdk.directory) { include("files/**", "defs/**", "extensions/**", "port/**", "providers/**") })
        externalInputs.from(sdk.externalInputs)
        runtimeModules.from(runtime)
        distributionRoot.set(distribution.map { it.root })
        compilerInputs.from(distribution.map { listOf(it.compilerFingerprint, it.compilerRevision, it.stdlib) })
        compilerClasspath.from(distribution.map { it.compilerClasspath })
        konanDataDir.set(providers.gradleProperty("konan.data.dir"))
        llvmNm.set(platformManager.resolveLlvmUtility("llvm-nm"))
        sourceRevision.set(nativeSourceRevision())
        manifest.put("id", sdk.id)
        manifest.put("abiVersion", sdk.abiVersion.toString())
        sdk.family?.let { manifest.put("family", it) }
        sdk.compilerExtension?.let { manifest.put("compilerExtension", it) }
        manifest.putAll(sdk.target.properties.mapKeys { "konan.${it.key}" })
        // Archives with dependencies are available for every host, unlike tools.
        if (sdk.target.properties.keys.any { it in TargetDescription.hostTargetProperties - "dependencies" }) {
            manifest.put("host", HostManager.hostName)
        }
        val customOutput = providers.gradleProperty("customSdk.output").orNull
        if (customOutput != null) {
            outputDirectory.set(rootDir.resolve(customOutput))
        } else {
            outputDirectory.set(layout.buildDirectory.dir("customSdk/${sdk.id}.knsdk"))
        }
    }
}
