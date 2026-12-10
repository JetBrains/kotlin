/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.gradle.plugin.mpp.apple.SerializationTools
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.GradleSwiftExportModule
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal.GradleSwiftExportModules
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.tasks.CopySwiftExportIntermediatesForConsumer
import org.jetbrains.kotlin.gradle.util.buildProject
import org.gradle.api.Project
import org.junit.jupiter.api.Assumptions
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CopySwiftExportIntermediatesForConsumerTest {

    @Test
    fun `test the task declares the files it writes into the products directory as its outputs`() {
        val project = buildProject()
        val products = project.projectDir.resolve("products")
        val library = project.projectDir.resolve("merged/libSwiftExportBinary.a").apply { parentFile.mkdirs(); writeText("") }
        val interfaces = project.projectDir.resolve("interfaces").apply {
            resolve("Shared.swiftmodule/arm64.swiftinterface").apply { parentFile.mkdirs(); writeText("") }
            resolve("Other.swiftmodule/arm64.swiftinterface").apply { parentFile.mkdirs(); writeText("") }
            resolve("Shared.o").writeText("")
        }
        val includes = project.projectDir.resolve("OtherIncludes").apply {
            resolve("SharedBridge/Shared.h").apply { parentFile.mkdirs(); writeText("") }
            resolve("SharedBridge/module.modulemap").writeText("")
        }
        val modulesFile = project.projectDir.resolve("modules.json").apply {
            val shared = GradleSwiftExportModule.SwiftOnly(parentFile.resolve("files/Shared/Shared.swift"), "Shared", emptyList())
            writeText(SerializationTools.writeToJson(GradleSwiftExportModules(listOf(shared)), baseDirectory = parentFile))
        }

        val task = project.tasks.register("copyDebugSPMIntermediates", CopySwiftExportIntermediatesForConsumer::class.java) { task ->
            task.builtProductsDirectory.set(products)
            task.library.set(library)
            task.libraryName.set("libShared.a")
            task.addInterface(project.provider { interfaces })
            task.includes.from(includes)
            task.filterInterfacesToOwnModules.set(true)
            task.swiftModulesFile.set(modulesFile)
        }.get()

        val expected = setOf(
            products.resolve("libShared.a"),
            products.resolve("Shared.swiftmodule/arm64.swiftinterface"),
            products.resolve("SharedBridge/Shared.h"),
            products.resolve("SharedBridge/module.modulemap"),
        )
        assertTrue(task.outputs.hasOutput, "The task has to declare outputs to ever be up to date")
        assertEquals(expected, task.copiedFiles.toSet())

        task.copy()
        assertEquals(expected + task.copiedFilesList.get().asFile, products.walkTopDown().filter { it.isFile }.toSet())
    }

    @Test
    fun `test every interface is copied when the task does not filter them`() {
        val project = buildProject()
        val products = project.projectDir.resolve("products")
        val interfaces = project.projectDir.resolve("interfaces").apply {
            resolve("Shared.swiftmodule/arm64.swiftinterface").apply { parentFile.mkdirs(); writeText("") }
            resolve("Other.swiftmodule/arm64.swiftinterface").apply { parentFile.mkdirs(); writeText("") }
        }

        val task = project.tasks.register("copyDebugSPMIntermediates", CopySwiftExportIntermediatesForConsumer::class.java) { task ->
            task.builtProductsDirectory.set(products)
            task.library.set(project.projectDir.resolve("libSwiftExportBinary.a").apply { writeText("") })
            task.libraryName.set("libShared.a")
            task.addInterface(project.provider { interfaces })
        }.get()

        assertEquals(
            setOf(
                products.resolve("libShared.a"),
                products.resolve("Shared.swiftmodule/arm64.swiftinterface"),
                products.resolve("Other.swiftmodule/arm64.swiftinterface"),
            ),
            task.copiedFiles.toSet(),
        )
    }

    @Test
    fun `test a rename deletes the files copied for the old module and keeps the files Xcode put there`() {
        val project = buildProject()
        val products = project.projectDir.resolve("products")
        // Files Xcode put there itself
        val app = products.resolve("iosApp.app/iosApp").apply { parentFile.mkdirs(); writeText("") }
        val xcodeFileInModule = products.resolve("Shared.swiftmodule/Project/arm64.swiftsourceinfo").apply {
            parentFile.mkdirs()
            writeText("")
        }

        val task = project.registerCopyTask(products, "Shared").get()
        task.copy()
        project.configureCopyTask(task, "SharedRenamed")
        task.copy()

        assertEquals(
            setOf(
                products.resolve("libSharedRenamed.a"),
                products.resolve("SharedRenamed.swiftmodule/arm64.swiftinterface"),
                products.resolve("SharedBridge_SharedRenamed/Shared.h"),
                task.copiedFilesList.get().asFile,
                app,
                xcodeFileInModule,
            ),
            products.walkTopDown().filter { it.isFile }.toSet(),
        )
        assertFalse(products.resolve("SharedBridge_Shared").exists(), "The directory of the old bridge headers stayed")
    }

    @Test
    fun `test a failed deletion fails the task and the next run deletes the file`() {
        val project = buildProject()
        val products = project.projectDir.resolve("products")

        val task = project.registerCopyTask(products, "Shared").get()
        task.copy()
        val copiedFilesList = task.copiedFilesList.get().asFile
        val listAfterFirstRun = copiedFilesList.readLines()
        val oldBridge = products.resolve("SharedBridge_Shared")
        project.configureCopyTask(task, "SharedRenamed")

        oldBridge.setWritable(false)
        try {
            // Not every file system, or user, is stopped by a read-only directory
            Assumptions.assumeTrue(!Files.isWritable(oldBridge.toPath()))
            assertFailsWith<IOException> { task.copy() }
        } finally {
            oldBridge.setWritable(true)
        }
        assertEquals(listAfterFirstRun, copiedFilesList.readLines(), "The list lost track of the file that was not deleted")

        task.copy()
        assertFalse(oldBridge.exists(), "The directory of the old bridge headers stayed")
    }

    private fun Project.registerCopyTask(products: File, moduleName: String) =
        tasks.register("copyDebugSPMIntermediates", CopySwiftExportIntermediatesForConsumer::class.java) { task ->
            task.builtProductsDirectory.set(products)
            configureCopyTask(task, moduleName)
        }

    /** Points [task] at what the pipeline produces for [moduleName]. */
    private fun Project.configureCopyTask(task: CopySwiftExportIntermediatesForConsumer, moduleName: String) {
        val outputs = projectDir.resolve("outputs/$moduleName")
        val interfaces = outputs.resolve("interfaces").apply {
            resolve("$moduleName.swiftmodule/arm64.swiftinterface").apply { parentFile.mkdirs(); writeText("") }
        }
        val includes = outputs.resolve("includes").apply {
            resolve("SharedBridge_$moduleName/Shared.h").apply { parentFile.mkdirs(); writeText("") }
        }
        task.library.set(outputs.resolve("libSwiftExportBinary.a").apply { writeText("") })
        task.libraryName.set("lib$moduleName.a")
        task.interfaces.setFrom(interfaces)
        task.includes.setFrom(includes)
    }
}
