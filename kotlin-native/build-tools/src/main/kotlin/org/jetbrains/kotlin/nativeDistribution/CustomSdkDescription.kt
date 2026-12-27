/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.bitcode.CompileToBitcodeExtension
import org.jetbrains.kotlin.clangArgs
import org.jetbrains.kotlin.dependencies.NativeDependenciesExtension
import org.jetbrains.kotlin.io.resolvablePropertyString
import org.jetbrains.kotlin.konan.properties.KonanPropertiesLoader
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.PlatformManager
import org.jetbrains.kotlin.konan.target.TargetDescription
import org.jetbrains.kotlin.konan.target.hostTargetSuffix
import org.jetbrains.kotlin.konan.target.withSanitizer
import org.jetbrains.kotlin.platformManager
import org.jetbrains.kotlin.resolveLlvmUtility
import java.io.File
import java.util.Properties

/** The `target.json` file of an SDK. */
internal class CustomSdkDescription(
        val target: TargetDescription,
        /** The OS family from the file. Without it, the family follows from the target triple. */
        val family: String?,
        val abiVersion: Int,
        val runtimeCompilerArgs: List<String>,
        val compilerExtension: String?,
) {
    val id: String get() = target.name
    val directory: File get() = target.root

    /** Toolchain and sysroot directories that are not a part of the SDK. */
    val externalInputs: List<File>
        get() = target.properties.mapNotNull { (key, value) -> externalSdkInput(key, value, target.properties["dependencies"]) }

    /** Finds the mistakes that would only show up as unclear errors of Clang, or later, when linking a program with the SDK. */
    fun validate(konanProperties: Properties) {
        for ((key, value) in target.properties) {
            for (reference in Regex("""\$(?:\{([^}]*)}|([^/\s]*))""").findAll(value)) {
                val name = reference.groupValues.drop(1).joinToString("")
                require(konanProperties.containsKey(name)) { "Unknown property '$name' in '$key' of the target '$id'." }
            }
        }
        for ((key, value) in target.defaultProperties + target.properties) {
            if (key !in fileProperties || !value.startsWith("@SDK@/")) continue
            val file = directory.resolve(value.removePrefix("@SDK@/"))
            require(file.exists()) { "Missing '$file'. It is the value of '$key' of the target '$id'." }
        }
        for (file in externalInputs) require(file.exists()) { "Missing '$file'. The target '$id' refers to it." }
    }
}

/** The properties with a path to a file or a directory. */
private val fileProperties = setOf("targetSysRoot", "targetToolchain", "gccToolchain", "linker")

/** The file or directory in the [value] of a [property] if it isn't a part of the SDK or of the distribution. */
internal fun externalSdkInput(property: String, value: String, dependencies: String?): File? {
    if (property !in fileProperties) return null
    // The Kotlin revision determines everything that comes with the distribution.
    if (value.startsWith("@SDK@/") || value.startsWith("$")) return null
    if (value.substringBefore('/') in dependencies.orEmpty().split(' ').filter { it.isNotEmpty() }) return null
    return File(value).also {
        require(it.isAbsolute) {
            "Use '@SDK@/files/', a property from konan.properties, one of the 'dependencies' or an absolute path " +
                    "for the SDK property '$property'."
        }
    }
}

internal fun Project.customSdkDescription(): CustomSdkDescription? {
    val path = providers.gradleProperty("customSdk.description").orNull ?: return null
    val file = rootDir.resolve(path).normalize()
    require(file.isFile) { "Missing SDK description '$file'." }
    return parseCustomSdkDescription(file)
}

internal fun parseCustomSdkDescription(file: File): CustomSdkDescription {
    val json = JsonParser.parseString(file.readText()).asJsonObject
    fun JsonElement?.string(key: String): String {
        require(this != null && isJsonPrimitive && asJsonPrimitive.isString) { "Expected a string for '$key' in '$file'." }
        return asString
    }

    val family = json.get("family")?.string("family")
    val otherKeys = setOf("id", "family", "abiVersion", "compilerExtension", "runtimeCompilerArgs")
    return CustomSdkDescription(
            target = TargetDescription(
                    name = json.get("id").string("id"),
                    family = family,
                    properties = json.entrySet().filter { it.key !in otherKeys }.associate { (key, value) -> key to value.string(key) },
                    root = file.parentFile,
            ),
            family = family,
            abiVersion = json.get("abiVersion")?.let {
                requireNotNull(it.toString().toIntOrNull()?.takeIf { version -> version > 0 }) {
                    "Expected a positive integer for 'abiVersion' in '$file'."
                }
            } ?: 1,
            runtimeCompilerArgs = json.get("runtimeCompilerArgs")?.let { args ->
                require(args.isJsonArray) { "Expected an array of strings for 'runtimeCompilerArgs' in '$file'." }
                args.asJsonArray.map { it.string("runtimeCompilerArgs") }
            }.orEmpty(),
            compilerExtension = json.get("compilerExtension")?.string("compilerExtension"),
    )
}

/** Describes a [target] of the distribution like in `target.json`, to start a new SDK from it. */
internal fun PlatformManager.describeTarget(target: KonanTarget): String {
    require(!target.family.isAppleFamily) { "External targets for Apple platforms aren't supported. Choose another target than '$target'." }
    val konanProperties = (loader(target) as KonanPropertiesLoader).properties
    val properties = buildMap {
        for (name in TargetDescription.targetProperties) konanProperties.getProperty("$name.$target")?.let { put(name, it) }
        val hostTarget = hostTargetSuffix(HostManager.host, target)
        for (name in TargetDescription.hostTargetProperties) konanProperties.getProperty("$name.$hostTarget")?.let { put(name, it) }
        // Only the Android linker runs tools of this toolchain. Without the property, the SDK works on every host.
        if (target.family != Family.ANDROID) remove("targetToolchain")
    }
    val id = "my-target"
    val defaults = TargetDescription(id, null, properties, File(id)).defaultProperties

    // Values can refer to the same tool in different ways.
    fun resolve(value: String?): String =
            Properties().apply { putAll(konanProperties); setProperty("value", value.orEmpty()) }.resolvablePropertyString("value").orEmpty()

    val description = properties.filter { (name, value) -> resolve(defaults[name]) != resolve(value) }.toMutableMap()
    // Kotlin/Native also downloads tools that an SDK doesn't use, like a debugger.
    val used = description.filterKeys { it != "dependencies" }.values.map { resolve(it) }
    description.computeIfPresent("dependencies") { _, dependencies ->
        dependencies.split(' ').filter { name -> name.isNotEmpty() && used.any { resolve(name) in it } }.joinToString(" ").ifEmpty { null }
    }
    return GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(mapOf("id" to id) + description)
}

/** Add the sources and flags of the SDK selected by `customSdk.description` to the runtime for its target. */
fun Project.configureCustomSdkRuntime() {
    val sdk = customSdkDescription() ?: return
    sdk.validate((platformManager.loader(sdk.target.target) as KonanPropertiesLoader).properties)
    val include = sdk.directory.resolve("files/include")
    val port = sdk.directory.resolve("port")
    val compilerArgs = listOfNotNull("-I$include".takeIf { include.isDirectory }) +
            sdk.runtimeCompilerArgs.map { it.replace("@SDK@", sdk.directory.path) }
    val platforms = platformManager
    val llvm = extensions.getByType<NativeDependenciesExtension>().llvmDependency
    val checkTarget = tasks.register<CheckCustomSdkTarget>("checkCustomSdkTarget") {
        description = "Checks that Kotlin/Native and Clang agree about the target of -PcustomSdk.description=<path to target.json>."
        dependsOn(llvm)
        target.set(sdk.target)
        clang.set(platforms.resolveLlvmUtility("clang"))
        arguments.set(platforms.clangArgs(sdk.target.target, "clang") + compilerArgs)
    }
    val runtime = extensions.getByType<CompileToBitcodeExtension>().target(sdk.target.target.withSanitizer())
    for (module in runtime.mainSourceSets) {
        module.compileTask.configure {
            dependsOn(checkTarget)
            if (module.moduleName == "porting") {
                // Each file implements one service. The SDK replaces a service with its own file of the same name.
                inputFiles.setFrom(
                        module.inputFiles.filter { !port.resolve(it.name).exists() },
                        fileTree(port) { include("*.cpp") },
                )
                inputs.files(fileTree(port)).withPathSensitivity(PathSensitivity.RELATIVE)
            }
            inputs.files(fileTree(sdk.directory) { include("files/**") }, sdk.externalInputs)
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            inputs.property("targetProperties", sdk.target.properties)
            arguments.addAll(compilerArgs)
        }
    }
}
