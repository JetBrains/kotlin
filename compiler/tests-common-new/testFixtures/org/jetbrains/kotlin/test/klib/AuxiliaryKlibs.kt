/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.klib

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.test.ApplicationEnvironmentDisposer
import org.jetbrains.kotlin.test.TestInfrastructureException
import org.jetbrains.kotlin.test.checkTestInfrastructure
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.auxiliaryLibraryProviders
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.util.CompiledLibraryCache
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * The KLIBs of the [auxiliary libraries][AuxiliaryLibrary] compiled so far, shared by all the tests of the test run.
 */
private val compiledAuxiliaryKlibs = CompiledLibraryCache()

/**
 * The KLIBs of the [auxiliary libraries][AuxiliaryLibrary] the given [module] is to be compiled against: those it needs itself,
 * and those its transitive dependencies need, as their declarations may be exposed to the module.
 *
 * A library is compiled by the [auxiliaryKlibCompiler] on the first request. It is an empty list, and no compiler is needed,
 * when the test has no [auxiliaryLibraryProviders] or none of them has a library for the modules in question.
 */
fun TestServices.auxiliaryKlibsFor(module: TestModule): List<File> {
    return AuxiliaryKlibsCollector().apply { addKlibsOf(this@auxiliaryKlibsFor, module) }.klibs
}

/**
 * The KLIBs of the [auxiliary libraries][AuxiliaryLibrary] all the modules of the given tests need, to link the tests together.
 * Every library is there once, however many modules and tests need it.
 *
 * @param testServicesOfTests The services of every test to link. A test is linked alone unless it is a part of a grouped batch.
 */
fun auxiliaryKlibsOfTests(testServicesOfTests: Iterable<TestServices>): List<File> {
    val collector = AuxiliaryKlibsCollector()
    for (testServices in testServicesOfTests) {
        for (module in testServices.moduleStructure.modules) {
            collector.addKlibsOf(testServices, module)
        }
    }
    return collector.klibs
}

/**
 * Collects the KLIBs of the libraries of modules, dependencies first. So does [auxiliaryKlibsOfTests], as a module always follows
 * its dependencies in the module structure.
 *
 * It keeps one KLIB per library: the first met. The modules of a test, or the tests of a batch, may need different compilations
 * of the same library (see [AuxiliaryKlibCompiler.compilationKey]). They declare the same, so linking more than one of them would
 * end up with clashing declarations.
 */
private class AuxiliaryKlibsCollector {
    private val klibsByLibraryName = LinkedHashMap<String, File>()
    private val visitedModules = HashSet<Pair<TestServices, String>>()

    val klibs: List<File>
        get() = klibsByLibraryName.values.toList()

    fun addKlibsOf(testServices: TestServices, module: TestModule) {
        if (!visitedModules.add(testServices to module.name)) return
        for (dependency in module.allDependencies) {
            addKlibsOf(testServices, dependency.dependencyModule)
        }
        for (provider in testServices.auxiliaryLibraryProviders) {
            for (library in provider.auxiliaryLibraries(module)) {
                if (library.name !in klibsByLibraryName) {
                    klibsByLibraryName[library.name] = testServices.getOrCompileAuxiliaryKlib(library, module)
                }
            }
        }
    }
}

private fun TestServices.getOrCompileAuxiliaryKlib(library: AuxiliaryLibrary, module: TestModule): File {
    val compiler = auxiliaryKlibCompiler
    val key = listOf(library.name, library.sources.joinToString(), compiler.compilationKey(module)).joinToString("; ")
    return compiledAuxiliaryKlibs.getOrCompile(key) {
        // The KLIB is kept until the end of the test run, and the one of a failed compilation is not cached at all.
        val directory = createTempDirectory("auxiliaryKlib-${library.name}").toFile()
        Disposer.register(ApplicationEnvironmentDisposer.ROOT_DISPOSABLE) { directory.deleteRecursively() }
        try {
            val sourcesDirectory = directory.resolve("sources").apply { mkdirs() }
            val sources = library.sources.map { source ->
                sourcesDirectory.resolve(source.path.substringAfterLast('/')).also { sourceFile ->
                    checkTestInfrastructure(!sourceFile.exists()) {
                        "The auxiliary library `${library.name}` has several sources named `${sourceFile.name}`"
                    }
                    sourceFile.writeText(source.readText())
                }
            }
            compiler.compile(library, sources, module, outputDirectory = directory.resolve("klib").apply { mkdirs() })
        } catch (e: Throwable) {
            directory.deleteRecursively()
            // A failure here is no failure of the test data, but of the test infrastructure, so it's reported as such:
            // muting it, as a compilation error of the test, would silently mute every test using the library.
            throw TestInfrastructureException("Failed to compile the auxiliary library `${library.name}`: ${e.message}", e)
        }
    }
}
