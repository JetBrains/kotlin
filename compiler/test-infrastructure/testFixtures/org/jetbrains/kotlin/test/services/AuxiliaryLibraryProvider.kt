/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.services

import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.model.ServicesAndDirectivesContainer
import org.jetbrains.kotlin.test.model.TestModule
import java.net.URL

/**
 * A fixed set of helper sources that do not depend on the test using them. The sources are compiled once into a library
 * which every test module asking for it gets as a binary dependency.
 *
 * Unlike the files of an [AdditionalSourceProvider], which are compiled into every module they are added to,
 * the declarations of an auxiliary library exist only once, however many modules and tests use it.
 *
 * The content of a library must never depend on the test: directives may select which libraries a module gets,
 * but not which sources a library consists of. So two tests asking for the library of the same [name] share it.
 *
 * @property name The name the library is compiled under, unique among all auxiliary libraries.
 * @property sources The Kotlin sources of the library.
 * @property packages The packages the library declares. Tests must not declare anything in them:
 *   a grouped test keeps its references to these packages as they are, while its own packages are renamed.
 */
class AuxiliaryLibrary(
    val name: String,
    val sources: List<URL>,
    val packages: Set<FqName>,
) {
    override fun toString(): String = name
}

/**
 * Tells which [auxiliary libraries][AuxiliaryLibrary] the modules of a test need.
 *
 * Prefer it to an [AdditionalSourceProvider] for helper sources that are the same for any test and live in packages of their own.
 */
abstract class AuxiliaryLibraryProvider(val testServices: TestServices) : ServicesAndDirectivesContainer {
    /**
     * The libraries the given [module] needs itself. The libraries of its dependencies are not to be included.
     */
    abstract fun auxiliaryLibraries(module: TestModule): List<AuxiliaryLibrary>
}

class AuxiliaryLibraryProvidersContainer(val providers: List<AuxiliaryLibraryProvider>) : TestService

private val TestServices.auxiliaryLibraryProvidersContainer: AuxiliaryLibraryProvidersContainer by TestServices.testServiceAccessor()

val TestServices.auxiliaryLibraryProviders: List<AuxiliaryLibraryProvider>
    get() = auxiliaryLibraryProvidersContainer.providers
