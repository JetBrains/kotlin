/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.script.experimental.jvmhost

import org.jetbrains.kotlin.utils.KotlinPaths
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.ObjectInputStream
import java.net.URI
import java.net.URLClassLoader
import java.security.MessageDigest
import java.util.jar.JarEntry
import java.util.jar.JarInputStream
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import kotlin.reflect.KClass
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.FileScriptSource
import kotlin.script.experimental.jvm.JvmDependency
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.impl.*
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvm.loadDependencies
import kotlin.script.experimental.jvm.util.scriptCompilationClasspathFromContextOrNull
import kotlin.script.experimental.util.PropertiesCollection

// TODO: generate execution code (main)

open class BasicJvmScriptClassFilesGenerator(val outputDir: File) : ScriptEvaluator {

    override suspend operator fun invoke(
        compiledScript: CompiledScript,
        scriptEvaluationConfiguration: ScriptEvaluationConfiguration
    ): ResultWithDiagnostics<EvaluationResult> {
        try {
            if (compiledScript !is KJvmCompiledScript)
                return failure("Cannot generate classes: unsupported compiled script type $compiledScript")
            val module = (compiledScript.getCompiledModule() as? KJvmCompiledModuleInMemory)
                ?: return failure("Cannot generate classes: unsupported module type ${compiledScript.getCompiledModule()}")
            for ([path, bytes] in module.compilerOutputFiles) {
                File(outputDir, path).apply {
                    if (!parentFile.isDirectory) {
                        parentFile.mkdirs()
                    }
                    writeBytes(bytes)
                }
            }
            return ResultWithDiagnostics.Success(EvaluationResult(ResultValue.NotEvaluated, scriptEvaluationConfiguration))
        } catch (e: Throwable) {
            return ResultWithDiagnostics.Failure(
                e.asDiagnostics(customMessage = "Cannot generate script classes: ${e.message}", path = compiledScript.sourceLocationId)
            )
        }
    }
}

fun KJvmCompiledScript.saveToJar(outputJar: File) {
    val module = (getCompiledModule() as? KJvmCompiledModuleInMemory)
        ?: throw IllegalArgumentException("Unsupported module type ${getCompiledModule()}")
    val dependenciesFromScript = recursiveJvmClassPath()
    val dependenciesForMain = scriptCompilationClasspathFromContextOrNull(
        KotlinPaths.Jar.ScriptingLib.baseName, KotlinPaths.Jar.ScriptingJvmLib.baseName,
        classLoader = this::class.java.classLoader,
        wholeClasspath = false
    ) ?: emptyList()
    // saving only existing files, so the check for the existence in the loadScriptFromJar is meaningful
    val dependencies = (dependenciesFromScript + dependenciesForMain).distinct().filter { it.exists() }
    FileOutputStream(outputJar).use { fileStream ->
        val manifest = Manifest()
        manifest.mainAttributes.apply {
            putValue("Manifest-Version", "1.0")
            putValue("Created-By", "JetBrains Kotlin")
            if (dependencies.isNotEmpty()) {
                // TODO: implement options for various cases - paths as is (now), absolute paths (local execution only), names only (most likely as a hint only), fat jar
                putValue("Class-Path", dependencies.joinToString(" ") { it.toURI().toURL().toExternalForm() })
            }
            putValue("Main-Class", scriptClassFQName)
        }
        JarOutputStream(fileStream, manifest).use { jarStream ->
            jarStream.putNextEntry(JarEntry(scriptMetadataPath(scriptClassFQName)))
            jarStream.write(copyWithoutModule().toBytes())
            jarStream.closeEntry()
            for ([path, bytes] in module.compilerOutputFiles) {
                jarStream.putNextEntry(JarEntry(path))
                jarStream.write(bytes)
                jarStream.closeEntry()
            }
            jarStream.finish()
            jarStream.flush()
        }
        fileStream.flush()
    }
}

private fun CompiledScript.recursiveJvmClassPath(): List<File> {
    val processedScripts = mutableSetOf<CompiledScript>()
    val classPath = mutableListOf<File>()

    fun collect(script: CompiledScript) {
        if (!processedScripts.add(script)) return
        script.compilationConfiguration[ScriptCompilationConfiguration.dependencies]
            ?.filterIsInstance<JvmDependency>()
            ?.forEach { classPath.addAll(it.classpath) }
        script.otherScripts.forEach(::collect)
    }

    collect(this)
    return classPath
}

fun File.loadScriptFromJar(checkMissingDependencies: Boolean = true): CompiledScript? {
    val [className: String?, classPathUrls, scriptMetadata] = this.inputStream().use { ostr ->
        JarInputStream(ostr).use { jarStream ->
            val mainAttributes = jarStream.manifest?.mainAttributes
            val className = mainAttributes?.getValue("Main-Class")
            Triple(
                className,
                mainAttributes?.getValue("Class-Path")?.split(" ") ?: emptyList(),
                className?.let { jarStream.readEntry(scriptMetadataPath(it)) }
            )
        }
    }
    if (className == null || scriptMetadata == null) return null

    val script = try {
        ObjectInputStream(ByteArrayInputStream(scriptMetadata)).use { it.readObject() as KJvmCompiledScript }
    } catch (_: Exception) {
        return null
    }

    val classPath = classPathUrls.mapNotNullTo(mutableListOf(this)) { cpEntry ->
        File(URI(cpEntry)).takeIf { it.exists() } ?: File(cpEntry).takeIf { it.exists() }
    }
    if (!checkMissingDependencies || classPathUrls.size + 1 == classPath.size) {
        return KJvmCompiledScriptLazilyLoadedFromClasspath(script, classPath)
    } else {
        // Assuming that some script dependencies are not accessible anymore so the script is not valid and should be recompiled to reresolve dependencies
        return null
    }
}

open class BasicJvmScriptJarGenerator(val outputJar: File) : ScriptEvaluator {

    override suspend operator fun invoke(
        compiledScript: CompiledScript,
        scriptEvaluationConfiguration: ScriptEvaluationConfiguration
    ): ResultWithDiagnostics<EvaluationResult> {
        try {
            if (compiledScript !is KJvmCompiledScript)
                return failure("Cannot generate jar: unsupported compiled script type $compiledScript")
            compiledScript.saveToJar(outputJar)
            return ResultWithDiagnostics.Success(EvaluationResult(ResultValue.NotEvaluated, scriptEvaluationConfiguration))
        } catch (e: Throwable) {
            return ResultWithDiagnostics.Failure(
                e.asDiagnostics(customMessage = "Cannot generate script jar: ${e.message}", path = compiledScript.sourceLocationId)
            )
        }
    }
}

private class KJvmCompiledScriptLazilyLoadedFromClasspath(
    private val script: KJvmCompiledScript,
    private val classPath: List<File>
) : CompiledScript {

    private var loadedScript: KJvmCompiledScript? = null

    fun getScriptOrError(): KJvmCompiledScript = loadedScript ?: throw RuntimeException("Compiled script is not loaded yet")

    override suspend fun getClass(scriptEvaluationConfiguration: ScriptEvaluationConfiguration?): ResultWithDiagnostics<KClass<*>> {
        if (loadedScript == null) {
            val actualEvaluationConfiguration = scriptEvaluationConfiguration ?: ScriptEvaluationConfiguration()
            val baseClassLoader = actualEvaluationConfiguration[ScriptEvaluationConfiguration.jvm.baseClassLoader]
            val loadDependencies = actualEvaluationConfiguration[ScriptEvaluationConfiguration.jvm.loadDependencies]!!
            val classLoader = URLClassLoader(
                classPath.let { if (loadDependencies) it else it.take(1) }.map { it.toURI().toURL() }.toTypedArray(),
                baseClassLoader
            )
            loadedScript = script.withModuleFromClassLoader(classLoader)
        }
        return getScriptOrError().getClass(scriptEvaluationConfiguration)
    }

    override val compilationConfiguration: ScriptCompilationConfiguration
        get() = script.compilationConfiguration

    override val sourceLocationId: String?
        get() = script.sourceLocationId

    override val otherScripts: List<CompiledScript>
        get() = script.otherScripts

    override val resultField: Pair<String, KotlinType>?
        get() = script.resultField
}

private fun JarInputStream.readEntry(path: String): ByteArray? {
    while (true) {
        val entry = nextJarEntry ?: return null
        if (entry.name == path) return readBytes()
    }
}

private fun failure(msg: String) =
    ResultWithDiagnostics.Failure(msg.asErrorDiagnostics())

internal fun KJvmCompiledScript.withImportedScriptsHashes(): KJvmCompiledScript {
    val hashes = importedScriptsLocations().filterNotNull()
        .filter { File(it).isFile }
        .associateWith { FileScriptSource(File(it)).sourceHash() }
    if (hashes.isEmpty()) return this
    return KJvmCompiledScript(
        sourceLocationId,
        compilationConfiguration.with { importedScriptsHashes(hashes) },
        scriptClassFQName,
        resultField,
        otherScripts,
        getCompiledModule()
    )
}

internal fun CompiledScript.importedScriptsAreUpToDate(): Boolean {
    val hashes = compilationConfiguration[ScriptCompilationConfiguration.importedScriptsHashes].orEmpty()
    return try {
        importedScriptsLocations().all { location ->
            if (location == null) return@all false
            val file = File(location)
            val hash = hashes[location]
            hash != null && file.isFile && FileScriptSource(file).sourceHash() == hash
        }
    } catch (_: IOException) {
        false
    }
}

private fun CompiledScript.importedScriptsLocations(): Set<String?> {
    val locations = linkedSetOf<String?>()
    fun collect(script: CompiledScript) {
        script.otherScripts.forEach { imported ->
            locations.add(imported.sourceLocationId)
            collect(imported)
        }
    }
    collect(this)
    return locations
}

private fun SourceCode.sourceHash(): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/**
 * The hashes of the [importScripts] sources read when storing the compiled script in the cache, keyed by the source location id.
 * Only sources backed by an existing file are included, so that the hashes can be rechecked later.
 */
val ScriptCompilationConfigurationKeys.importedScriptsHashes: PropertiesCollection.Key<Map<String, String>> by PropertiesCollection.key<Map<String, String>>()
