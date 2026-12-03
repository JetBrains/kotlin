/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.services

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.FIR_PARSER
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.singleOrZeroValue
import org.jetbrains.kotlin.test.services.configuration.JvmEnvironmentConfigurator

/**
 * Skips the tests that have a module using both the PSI parser and java-direct.
 * It's possible only if java-direct is forced with `// USE_PSI_JAVA_FACADE: false`.
 *
 * java-direct currently creates LightTree-based sources for Java declarations, but the syntax component of a session with the PSI parser
 * accepts only PSI-based sources, so FIR2IR fails on such declarations.
 * The combination doesn't exist outside of tests: by default, the tests with the PSI parser use the PSI Java facade.
 */
class JavaDirectWithPsiParserSuppressor(testServices: TestServices) : MetaTestConfigurator(testServices) {
    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(FirDiagnosticsDirectives, JvmEnvironmentConfigurationDirectives)

    override fun shouldSkipTest(): Boolean {
        return testServices.moduleStructure.modules.any { module ->
            val directives = module.directives
            directives.singleOrZeroValue(FIR_PARSER) == FirParser.Psi && JvmEnvironmentConfigurator.usesJavaDirect(directives)
        }
    }
}
