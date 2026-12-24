/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.klib

import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.TestService
import org.jetbrains.kotlin.test.services.TestServices
import java.io.File

/**
 * Compiles [auxiliary libraries][AuxiliaryLibrary] into KLIBs with the compiler of the tested backend.
 *
 * A library is compiled apart from the tests using it, and its KLIB is shared by all the tests that need the same compilation
 * of it, as told by [compilationKey].
 */
abstract class AuxiliaryKlibCompiler(protected val testServices: TestServices) : TestService {
    /**
     * Tells apart the compilations of the same library that give different KLIBs.
     *
     * The key must reflect everything, besides the library itself, that [compile] passes to the compiler for the given [module]:
     * the target, the libraries to compile against, the language version, and so on.
     */
    abstract fun compilationKey(module: TestModule): String

    /**
     * Compiles the [sources] of the [library] into a KLIB in the [outputDirectory], the way the given [module] needs it.
     *
     * @return The compiled KLIB.
     * @throws Exception If the compilation has failed.
     */
    abstract fun compile(library: AuxiliaryLibrary, sources: List<File>, module: TestModule, outputDirectory: File): File
}

val TestServices.auxiliaryKlibCompiler: AuxiliaryKlibCompiler by TestServices.testServiceAccessor()
