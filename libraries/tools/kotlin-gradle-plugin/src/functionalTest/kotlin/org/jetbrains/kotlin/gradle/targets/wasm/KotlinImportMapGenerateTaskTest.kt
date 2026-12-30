/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.wasm

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinImportMapGenerateTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinWebImportMap
import org.jetbrains.kotlin.gradle.util.buildProject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KotlinImportMapGenerateTaskTest {

    @Test
    fun `import map contains packages with entry point and skips packages without it`() {
        val project = buildProject()
        val nodeModules = project.file("node_modules")
        nodeModules.createPackage("main-entry", """{ "main": "lib/a.js" }""", "lib/a.js")
        nodeModules.createPackage("@scope/module-entry", """{ "module": "esm/index.mjs", "main": "cjs/index.js" }""", "esm/index.mjs")
        nodeModules.createPackage("index-entry", """{ "name": "index-entry" }""", "index.js")
        nodeModules.createPackage("types-only", """{ "types": "index.d.ts" }""", "index.d.ts")
        nodeModules.createPackage("types-only-with-empty-main", """{ "main": "", "types": "index.d.ts" }""", "index.d.ts")
        nodeModules.createPackage("@types/node", """{ "types": "index.d.ts" }""", "index.d.ts")
        // `exports` is not supported yet, KT-92331
        nodeModules.createPackage("exports-only", """{ "exports": { ".": "./dist/lib.js" } }""", "dist/lib.js")

        val task = project.registerImportMapTask(nodeModules = nodeModules, input = project.projectDir)
        task.generate()

        assertEquals(
            mapOf(
                "@scope/module-entry" to "/node_modules/@scope/module-entry/esm/index.mjs",
                "index-entry" to "/node_modules/index-entry/index.js",
                "main-entry" to "/node_modules/main-entry/lib/a.js",
            ),
            task.readImports()
        )
    }

    @Test
    fun `import map with flattened paths`() {
        val project = buildProject()
        val nodeModules = project.file("node_modules")
        nodeModules.createPackage("main-entry", """{ "main": "lib/a.js" }""", "lib/a.js")
        nodeModules.createPackage("types-only", """{ "types": "index.d.ts" }""", "index.d.ts")

        val task = project.registerImportMapTask(nodeModules = nodeModules, input = project.projectDir)
        task.flattenPaths.set(true)
        task.pathPrefix.set("./vendors")
        task.generate()

        assertEquals(mapOf("main-entry" to "./vendors/main-entry/lib/a.js"), task.readImports())
    }

    @Test
    fun `import map task fails on package with missing declared entry point`() {
        val project = buildProject()
        val nodeModules = project.file("node_modules")
        nodeModules.createPackage("main-entry", """{ "main": "lib/a.js" }""", "lib/a.js")
        nodeModules.createPackage("broken", """{ "main": "missing.js" }""")

        val task = project.registerImportMapTask(nodeModules = nodeModules, input = project.projectDir)

        val exception = assertFailsWith<IllegalStateException> { task.generate() }
        assertEquals(
            "Module broken declares entry point 'missing.js' in ${nodeModules.resolve("broken/package.json")}, but it can't be resolved",
            exception.message
        )
    }

    @Test
    fun `import map entries are resolved from input directory`() {
        val project = buildProject()
        // module names are collected from this directory
        val nodeModules = project.file("node_modules")
        nodeModules.createPackage("pkg", """{ "main": "a.js" }""", "a.js")
        // but resolved from another npm project with different entry points
        project.file("custom_npm/node_modules").createPackage("pkg", """{ "main": "b.js" }""", "b.js")

        val task = project.registerImportMapTask(nodeModules = nodeModules, input = project.file("custom_npm"))
        task.generate()

        assertEquals(mapOf("pkg" to "/custom_npm/node_modules/pkg/b.js"), task.readImports())
    }

    private fun Project.registerImportMapTask(nodeModules: File, input: File): KotlinImportMapGenerateTask =
        tasks.register("generateImportMapForTest", KotlinImportMapGenerateTask::class.java) {
            it.nodeModulesDirectory.set(nodeModules)
            it.inputDirectory.set(input)
            it.rootDirectory.set(projectDir)
            it.importMapFile.set(file("importmap.json"))
            it.importMapLoaderFile.set(file("importmap-loader.js"))
            it.getIsWindows.set(false)
        }.get()

    private fun KotlinImportMapGenerateTask.readImports(): Map<String, String> =
        KotlinWebImportMap.readFrom(importMapFile.get().asFile).imports

    private fun File.createPackage(name: String, packageJson: String, vararg files: String) {
        val packageDir = resolve(name)
        packageDir.mkdirs()
        packageDir.resolve("package.json").writeText(packageJson)
        for (file in files) {
            packageDir.resolve(file).apply {
                parentFile.mkdirs()
                writeText("export default {}")
            }
        }
    }
}
