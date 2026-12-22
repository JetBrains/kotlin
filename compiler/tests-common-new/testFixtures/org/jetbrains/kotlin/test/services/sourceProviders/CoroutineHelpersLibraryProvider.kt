/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.services.sourceProviders

import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.directives.AdditionalFilesDirectives
import org.jetbrains.kotlin.test.directives.AdditionalFilesDirectives.CHECK_STATE_MACHINE
import org.jetbrains.kotlin.test.directives.AdditionalFilesDirectives.WITH_COROUTINES
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.AuxiliaryLibraryProvider
import org.jetbrains.kotlin.test.services.TestServices
import java.net.URL

/**
 * Provides the coroutine helpers of the `helpers` package as auxiliary libraries, for the tests where the same helpers
 * compiled into several modules by [CoroutineHelpersSourceFilesProvider] would clash.
 *
 * The helpers that the `CHECK_STATE_MACHINE` directive asks for make a library of their own, as an auxiliary library
 * must be the same for all tests. They keep a state, which the tests linked together share.
 *
 * The helpers of the `CHECK_TAIL_CALL_OPTIMIZATION` directive are not provided: they are for JVM only.
 */
class CoroutineHelpersLibraryProvider(testServices: TestServices) : AuxiliaryLibraryProvider(testServices) {
    override val directiveContainers: List<DirectivesContainer> =
        listOf(AdditionalFilesDirectives)

    override fun auxiliaryLibraries(module: TestModule): List<AuxiliaryLibrary> {
        if (WITH_COROUTINES !in module.directives) return emptyList()
        return listOfNotNull(
            COROUTINE_HELPERS,
            STATE_MACHINE_CHECKER.takeIf { CHECK_STATE_MACHINE in module.directives },
        )
    }

    companion object {
        private const val HELPERS_PATH = "diagnostics/helpers/coroutines"
        private val HELPERS_PACKAGE = FqName("helpers")

        val COROUTINE_HELPERS: AuxiliaryLibrary = AuxiliaryLibrary(
            name = "coroutineHelpers",
            sources = listOf(helper("CoroutineHelpers.kt")),
            packages = setOf(HELPERS_PACKAGE),
        )

        val STATE_MACHINE_CHECKER: AuxiliaryLibrary = AuxiliaryLibrary(
            name = "coroutineStateMachineChecker",
            sources = listOf(helper("CoroutineUtil.kt"), helper("StateMachineChecker.kt")),
            packages = setOf(HELPERS_PACKAGE),
        )

        private fun helper(fileName: String): URL = this::class.java.classLoader.getResource("$HELPERS_PATH/$fileName")!!
    }
}
