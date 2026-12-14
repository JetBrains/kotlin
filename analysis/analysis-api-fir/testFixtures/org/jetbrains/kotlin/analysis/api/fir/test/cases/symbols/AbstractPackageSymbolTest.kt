/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.symbols

import org.jetbrains.kotlin.analysis.api.packages.findPackage
import org.jetbrains.kotlin.analysis.api.packages.rootPackage
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.configuration.AnalysisApiBinaryLibraryIndexingMode
import org.jetbrains.kotlin.analysis.test.framework.services.configuration.AnalysisApiIndexingConfiguration
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.moduleStructure
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.jetbrains.kotlin.analysis.api.symbols.findPackage as findPackageSymbol

abstract class AbstractPackageSymbolTest : AbstractAnalysisApiBasedTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives)

    override fun configureTest(builder: TestConfigurationBuilder) {
        super.configureTest(builder)
        builder.apply {
            // Library indexing is disabled in the test suite as otherwise the package will be returned from the indexed files.
            // The package provider, however, must work even with library indexing disabled.
            useAdditionalService { AnalysisApiIndexingConfiguration(AnalysisApiBinaryLibraryIndexingMode.NO_INDEXING) }
        }
    }

    @Suppress("DEPRECATION")
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val allDirectives = testServices.moduleStructure.allDirectives

        analyze(mainFile) {
            for (packageName in allDirectives[Directives.HAS_PACKAGE]) {
                val kaPackage = findPackage(packageName)
                assertNotNull(kaPackage, "Package '$packageName' should exist")
                assertEquals(packageName, kaPackage.fqName)
                assertNotNull(findPackageSymbol(packageName), "Package symbol '$packageName' should exist")
            }

            for (packageName in allDirectives[Directives.NO_PACKAGE]) {
                assertNull(findPackage(packageName), "Package '$packageName' should not exist")
                assertNull(findPackageSymbol(packageName), "Package symbol '$packageName' should not exist")
            }

            val rootPackageByName = findPackage(FqName.ROOT)
            assertEquals(rootPackage, rootPackageByName)
            assertEquals(rootPackage.hashCode(), rootPackageByName.hashCode())
            assertEquals(FqName.ROOT, rootPackage.fqName)
        }
    }

    private object Directives : SimpleDirectivesContainer() {
        val HAS_PACKAGE by valueDirective(
            description = "Check whether the specified package exists",
            parser = ::parsePackageName
        )

        val NO_PACKAGE by valueDirective(
            description = "Check whether the specified package does not exist",
            parser = ::parsePackageName
        )

        private fun parsePackageName(value: String): FqName {
            return if (value == "<root>") FqName.ROOT else FqName(value)
        }
    }
}
