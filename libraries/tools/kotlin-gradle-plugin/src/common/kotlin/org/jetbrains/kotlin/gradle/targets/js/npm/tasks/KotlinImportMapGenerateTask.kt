/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.npm.tasks

import com.google.gson.Gson
import com.google.gson.JsonObject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.ir.nodeJsRoot
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProject.Companion.NODE_MODULES
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProject.Companion.PACKAGE_JSON
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProjectModules
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProjectModules.Companion.JS_SUFFIX
import org.jetbrains.kotlin.gradle.targets.js.npm.npmProject
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.isCurrentHostOsWindows
import org.jetbrains.kotlin.gradle.tasks.locateOrRegisterTask
import org.jetbrains.kotlin.gradle.utils.getFile
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.*


/**
 * A custom Gradle task for generating an import map and its corresponding loader script file
 * for JavaScript modules. The task processes dependencies from the `node_modules` directory
 * or a specified input directory.
 *
 * The generated import map is written as a JSON file, and the loader script file is
 * a script that includes the generated import map as an inline "importmap".
 *
 * The task works with Node.js modules and determines their paths based on user-configurable
 * options such as flattened paths and custom path prefixes. It also considers specific
 * module resolution rules in the `node_modules` directory.
 *
 * Task specifics:
 * 1. Generates an import map JSON file listing module paths.
 * 2. Creates a loader script file that injects the import map into an HTML page.
 * 3. Resolves Node.js modules based on standard Node.js resolution rules.
 */
@DisableCachingByDefault
abstract class KotlinImportMapGenerateTask : DefaultTask() {

    /**
     * Represents a collection of artifact files which are outputs of the installation process (e.g. lock files)
     */
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val installArtifacts: ConfigurableFileCollection

    /**
     * Represents a directory containing NPM project
     */
    @Deprecated(
        "This property is configured by the Kotlin Gradle plugin. Scheduled for removal in Kotlin 2.7."
    )
    @get:Internal
    abstract val inputDirectory: DirectoryProperty

    /**
     * The path that is used as a base for a relative path of modules
     */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    @Deprecated(
        "This property is configured by the Kotlin Gradle plugin. Scheduled for removal in Kotlin 2.7."
    )
    @get:Internal
    abstract val nodeModulesDirectory: DirectoryProperty

    /**
     * Represents the output file for the import map generated during the task execution.
     * This file contains the mapping of module names to their respective paths,
     * which is used for resolving module imports for JavaScript projects in JSON format
     */
    @get:OutputFile
    abstract val importMapFile: RegularFileProperty

    /**
     * Represents the output file location for the generated import map loader script.
     * It is supposed to be loaded in index.html
     */
    @get:OutputFile
    abstract val importMapLoaderFile: RegularFileProperty

    /**
     * Indicates whether the generated import map paths should be flattened.
     *
     * When set to `true`, module paths in the import map are flattened to simplify
     * the path structure, typically by removing intermediate directories. If `false`,
     * the paths retain their full directory hierarchy.
     *
     * This property is optional and defaults to `false` if not explicitly set.
     */
    @Deprecated(
        "This property is configured by the Kotlin Gradle plugin. Scheduled for removal in Kotlin 2.7."
    )
    @get:Input
    @get:Optional
    abstract val flattenPaths: Property<Boolean>

    /**
     * Specifies a prefix for module paths in the generated import map.
     *
     * This optional property allows customization of the path prefix used for referencing
     * modules. If specified, the provided prefix will be prepended to the module paths
     * in the resulting import map. This can be useful for aligning module resolution
     * with specific project directory structures or deployment requirements.
     *
     * By default, no prefix is applied.
     */
    @Deprecated(
        "This property is configured by the Kotlin Gradle plugin. Scheduled for removal in Kotlin 2.7."
    )
    @get:Input
    @get:Optional
    abstract val pathPrefix: Property<String>

    /**
     * Indicates whether the build is running on Windows.
     *
     * Windows requires special handling of links in `node_modules`, see [isSymlinkOrJunction].
     */
    @get:Input
    internal abstract val getIsWindows: Property<Boolean>

    /**
     * The location of [nodeModulesDirectory] relative to [rootDirectory].
     *
     * [nodeModulesDirectory] itself is not an input, because fingerprinting the whole `node_modules` would be expensive.
     * Its content is covered by [installArtifacts], but the import map must be regenerated if another directory is configured.
     */
    @get:Input
    internal val nodeModulesPath: Provider<String>
        @Suppress("DEPRECATION")
        get() = nodeModulesDirectory.zip(rootDirectory) { nodeModules, root ->
            nodeModules.asFile.relativeToOrSelf(root.asFile).invariantSeparatorsPath
        }

    /**
     * The location of [inputDirectory] relative to [rootDirectory].
     *
     * [inputDirectory] itself is not an input for the same reason as [nodeModulesDirectory], see [nodeModulesPath].
     */
    @get:Input
    internal val inputPath: Provider<String>
        @Suppress("DEPRECATION")
        get() = inputDirectory.zip(rootDirectory) { input, root ->
            input.asFile.relativeToOrSelf(root.asFile).invariantSeparatorsPath
        }

    @TaskAction
    fun generate() {
        @Suppress("DEPRECATION")
        val nodeModulesDir = nodeModulesDirectory.getFile()

        @Suppress("DEPRECATION")
        val inputDir = inputDirectory.getFile()

        val modules = NpmProjectModules(
            inputDir,
            packageJsonEntries = PACKAGE_JSON_ENTRIES,
            indexFileSuffixes = listOf(JS_SUFFIX, ".mjs")
        )

        val importMap = KotlinWebImportMap(
            imports = collectModuleNames(nodeModulesDir.toPath())
                .mapNotNull { moduleName ->
                    modulePath(modules, inputDir, moduleName)?.let {
                        moduleName to it
                    }
                }
                .toMap()
        )

        val text = importMap.toJson()
        importMapFile.getFile().writeText(text)

        importMapLoaderFile.getFile().writeText(
            """
            |const script = document.createElement('script');
            |script.type = 'importmap';
            |script.textContent = JSON.stringify($text);
            |document.currentScript.after(script);
            """.trimMargin()
        )
    }

    private fun collectModuleNames(nodeModulesDir: Path): List<String> {
        if (!nodeModulesDir.isDirectory()) return emptyList()

        return nodeModulesDir.listDirectoryEntries()
            // no follow symlinks because in node_modules we have installed workspaces, we don't need to resolve them
            .filter { it.isDirectory() && !it.isSymlinkOrJunction() }
            .flatMap { entry ->
                if (entry.name.startsWith("@")) {
                    if (entry.name.startsWith("@types")) return@flatMap emptyList()

                    entry.listDirectoryEntries()
                        .filter { it.isDirectory() && it.isNpmPackage() }
                        .map { "${entry.name}/${it.name}" }
                } else {
                    if (entry.isNpmPackage()) listOf(entry.name) else emptyList()
                }
            }
    }

    private fun Path.isNpmPackage(): Boolean = resolve(PACKAGE_JSON).isRegularFile()

    /**
     * Checks whether this path is a link that should not be followed: either a symbolic link,
     * or a Windows directory junction.
     *
     * Package managers link workspaces into `node_modules` as symbolic links on Unix-like systems,
     * but as directory junctions on Windows.
     *
     * Junctions use an NTFS reparse tag different from the one used by symbolic links,
     * so [Files.isSymbolicLink] reports `false` for them. Instead, any reparse point is reported
     * as "other" by [BasicFileAttributes.isOther] when links are not followed.
     */
    private fun Path.isSymlinkOrJunction(): Boolean {
        if (isSymbolicLink()) {
            return true
        }

        // Junctions exist on Windows only. On other operating systems "other" files are special files,
        // such as devices, pipes or sockets, which must not be treated as links
        if (!getIsWindows.get()) {
            return false
        }

        val attributes: BasicFileAttributes = try {
            Files.readAttributes(
                this,
                BasicFileAttributes::class.java,
                LinkOption.NOFOLLOW_LINKS
            )
        } catch (_: IOException) {
            // the entry could be concurrently removed or be inaccessible,
            // in this case there is nothing better to do than to treat it as a usual directory
            return false
        }

        return attributes.isOther
    }

    private fun modulePath(
        modules: NpmProjectModules,
        inputDir: File,
        moduleName: String,
    ): String? {
        val resolvedFile = modules.resolve(moduleName) ?: run {
            checkModuleCanBeSkipped(inputDir, moduleName)
            return null
        }

        @Suppress("DEPRECATION")
        val relativeFile = if (flattenPaths.getOrElse(false)) {
            val nodeModulesDir = resolvedFile.nearestNodeModules()
            resolvedFile.relativeTo(nodeModulesDir)
        } else resolvedFile.relativeTo(rootDirectory.getFile())
        @Suppress("DEPRECATION")
        return "${pathPrefix.getOrElse("")}/${relativeFile.invariantSeparatorsPath}"
    }

    /**
     * Packages without a JavaScript entry point (e.g. packages with type declarations only, such as `undici-types`)
     * can't be imported, so they are skipped.
     *
     * However, if `package.json` declares an entry point that doesn't exist, the package is broken,
     * and skipping it would only postpone the failure to runtime in the browser.
     */
    private fun checkModuleCanBeSkipped(inputDir: File, moduleName: String) {
        val packageJsonFile = findPackageJson(inputDir, moduleName)
        val packageJson = packageJsonFile?.let { readPackageJson(it) }
        val declaredEntry = packageJson?.let { declaredEntryPoint(it) }
        if (declaredEntry != null) {
            error("Module $moduleName declares entry point '$declaredEntry' in $packageJsonFile, but it can't be resolved")
        }

        if (packageJson?.has(PACKAGE_JSON_EXPORTS) == true) {
            logger.info(
                "Module $moduleName declares only the '$PACKAGE_JSON_EXPORTS' field in $packageJsonFile, " +
                        "which is not supported yet (see KT-92331). Skipped."
            )
            return
        }

        logger.info(
            "Module $moduleName has no JavaScript entry point " +
                    "(neither ${PACKAGE_JSON_ENTRIES.joinToString(" nor ") { "'$it'" }} in $PACKAGE_JSON, nor index file). Skipped."
        )
    }

    /**
     * Looks up `package.json` of [moduleName] in the same `node_modules` directories as [NpmProjectModules.resolve].
     */
    private fun findPackageJson(inputDir: File, moduleName: String): File? =
        generateSequence(inputDir) { it.parentFile }
            .map { it.resolve(NODE_MODULES).resolve(moduleName).resolve(PACKAGE_JSON) }
            .firstOrNull { it.isFile }

    private fun readPackageJson(packageJsonFile: File): JsonObject? =
        packageJsonFile.reader().use {
            Gson().fromJson(it, JsonObject::class.java)
        }

    private fun declaredEntryPoint(packageJson: JsonObject): String? =
        PACKAGE_JSON_ENTRIES.firstNotNullOfOrNull { key ->
            val value = packageJson.get(key)
            // An empty entry is used by some packages with type declarations only
            if (value != null && value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                value.asString.takeIf { it.isNotBlank() }
            } else null
        }

    private fun File.nearestNodeModules(): File {
        var current: File = this
        while (current.name != NODE_MODULES) {
            current = current.parentFile
        }

        return current
    }

    companion object {
        const val NAME = "generateImportMap"

        private val PACKAGE_JSON_ENTRIES = listOf("module", "main")

        private const val PACKAGE_JSON_EXPORTS = "exports"
    }
}

internal fun KotlinJsIrCompilation.locateOrRegisterImportMapGenerateTask(): TaskProvider<KotlinImportMapGenerateTask> =
    project.locateOrRegisterTask<KotlinImportMapGenerateTask>(npmProject.generateImportMapTaskName) {
        @Suppress("DEPRECATION")
        it.nodeModulesDirectory.convention(npmProject.nodeModulesDir)
        it.rootDirectory.set(project.rootDir)
        it.installArtifacts.from(nodeJsRoot().npmInstallTaskProvider.map { it.additionalFiles })
        @Suppress("DEPRECATION")
        it.inputDirectory.convention(npmProject.dir)
        it.importMapFile.convention(project.layout.buildDirectory.file("kotlin/${it.name}/importmap.json"))
        it.importMapLoaderFile.convention(project.layout.buildDirectory.file("kotlin/${it.name}/importmap-loader.js"))
        it.getIsWindows.value(project.providers.isCurrentHostOsWindows())
            .disallowChanges()
    }
