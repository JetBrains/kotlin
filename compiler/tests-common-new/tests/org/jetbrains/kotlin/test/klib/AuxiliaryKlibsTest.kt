/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.klib

import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.TestInfrastructureException
import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.model.DependencyDescription
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.DependencyRelation
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.AuxiliaryLibraryProvider
import org.jetbrains.kotlin.test.services.AuxiliaryLibraryProvidersContainer
import org.jetbrains.kotlin.test.services.TestModuleStructure
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.impl.TestModuleStructureImpl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class AuxiliaryKlibsTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `given a module with dependencies when collecting KLIBs then the libraries of its transitive dependencies come first`() {
        val [a, b, c] = List(3) { library() }
        val lib1 = module("lib1")
        val lib2 = module("lib2", lib1)
        val main = module("main", lib2)
        val other = module("other")
        val compiler = FakeCompiler()
        val services = testServices(
            listOf(lib1, lib2, main, other), compiler,
            mapOf("lib1" to listOf(a), "lib2" to listOf(b), "main" to listOf(a, c), "other" to listOf(library())),
        )

        assertEquals(listOf(a, b, c).map { it.name }, services.auxiliaryKlibsFor(main).map { it.nameWithoutExtension })
        assertEquals(listOf(a).map { it.name }, services.auxiliaryKlibsFor(lib1).map { it.nameWithoutExtension })
    }

    @Test
    fun `given the same compilation key when several tests need a library then it is compiled once`() {
        val library = library()
        val compiler = FakeCompiler()
        val main = module("main")
        val services1 = testServices(listOf(main), compiler, mapOf("main" to listOf(library)))
        val services2 = testServices(listOf(main), compiler, mapOf("main" to listOf(library)))

        val klib = services1.auxiliaryKlibsFor(main).single()

        assertEquals(listOf(klib), services1.auxiliaryKlibsFor(main))
        assertEquals(listOf(klib), services2.auxiliaryKlibsFor(main))
        assertEquals(1, compiler.compilations.get())
        assertEquals("Fake KLIB of ${library.name}: source of ${library.name}", klib.readText())
    }

    @Test
    fun `given different compilation keys when modules need a library then it is compiled for each key`() {
        val library = library()
        val compiler = FakeCompiler(compilationKey = { it.name })
        val main1 = module("main1")
        val main2 = module("main2")
        val services = testServices(listOf(main1, main2), compiler, mapOf("main1" to listOf(library), "main2" to listOf(library)))

        val klib1 = services.auxiliaryKlibsFor(main1).single()
        val klib2 = services.auxiliaryKlibsFor(main2).single()

        assertTrue(klib1 != klib2)
        assertEquals(2, compiler.compilations.get())
    }

    @Test
    fun `given tests needing different compilations of a library when linking them together then a single KLIB of it is linked`() {
        val [shared, own1, own2] = List(3) { library() }
        val compiler = FakeCompiler(compilationKey = { it.name })
        val main1 = module("main1")
        val main2 = module("main2")
        val services1 = testServices(listOf(main1), compiler, mapOf("main1" to listOf(shared, own1)))
        val services2 = testServices(listOf(main2), compiler, mapOf("main2" to listOf(shared, own2)))

        val klibs = auxiliaryKlibsOfTests(listOf(services1, services2))

        assertEquals(listOf(shared, own1, own2).map { it.name }, klibs.map { it.nameWithoutExtension })
        assertEquals(services1.auxiliaryKlibsFor(main1).first(), klibs.first())
    }

    @Test
    fun `given no libraries when collecting KLIBs then no compiler is needed`() {
        val main = module("main")
        val services = testServices(listOf(main), compiler = null, librariesByModule = emptyMap())

        assertEquals(emptyList<File>(), services.auxiliaryKlibsFor(main))
        assertEquals(emptyList<File>(), auxiliaryKlibsOfTests(listOf(services)))
    }

    @Test
    fun `given a failing compilation when a library is needed then it is an infrastructure error which is not cached`() {
        val library = library()
        val compiler = FakeCompiler(failures = 1)
        val main = module("main")
        val services = testServices(listOf(main), compiler, mapOf("main" to listOf(library)))

        val exception = assertThrows(TestInfrastructureException::class.java) { services.auxiliaryKlibsFor(main) }

        assertTrue(library.name in exception.message!!) { exception.message }
        assertTrue(services.auxiliaryKlibsFor(main).single().exists())
        assertEquals(2, compiler.compilations.get())
    }

    /** The compiled KLIBs are cached for the whole test run, so every test needs libraries of its own. */
    private fun library(): AuxiliaryLibrary {
        val name = "auxiliaryKlibsTest${libraryCounter.incrementAndGet()}"
        val source = tempDir.resolve("$name.kt").apply { writeText("source of $name") }
        return AuxiliaryLibrary(name, sources = listOf(source.toURI().toURL()), packages = setOf(FqName(name)))
    }

    private fun module(name: String, vararg dependencies: TestModule): TestModule = TestModule(
        name = name,
        files = emptyList(),
        allDependencies = dependencies.map { DependencyDescription(it, DependencyKind.Binary, DependencyRelation.RegularDependency) },
        directives = RegisteredDirectives.Empty,
        languageVersionSettings = LanguageVersionSettingsImpl.DEFAULT,
    )

    private fun testServices(
        modules: List<TestModule>,
        compiler: FakeCompiler?,
        librariesByModule: Map<String, List<AuxiliaryLibrary>>,
    ): TestServices = TestServices().apply {
        val provider = object : AuxiliaryLibraryProvider(this) {
            override fun auxiliaryLibraries(module: TestModule): List<AuxiliaryLibrary> = librariesByModule[module.name].orEmpty()
        }
        register(AuxiliaryLibraryProvidersContainer::class, AuxiliaryLibraryProvidersContainer(listOf(provider)))
        register(TestModuleStructure::class, TestModuleStructureImpl(modules, originalTestDataFiles = emptyList()))
        if (compiler != null) {
            register(AuxiliaryKlibCompiler::class, compiler)
        }
    }

    private class FakeCompiler(
        private val compilationKey: (TestModule) -> String = { "" },
        private var failures: Int = 0,
    ) : AuxiliaryKlibCompiler(TestServices()) {
        val compilations = AtomicInteger()

        override fun compilationKey(module: TestModule): String = compilationKey.invoke(module)

        override fun compile(library: AuxiliaryLibrary, sources: List<File>, module: TestModule, outputDirectory: File): File {
            compilations.incrementAndGet()
            if (failures-- > 0) error("No luck")
            return outputDirectory.resolve("${library.name}.klib").apply {
                writeText("Fake KLIB of ${library.name}: ${sources.joinToString { it.readText() }}")
            }
        }
    }

    private companion object {
        val libraryCounter = AtomicInteger()
    }
}
