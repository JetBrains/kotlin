/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.test.integration

import org.jetbrains.kotlin.kapt.test.KaptTestDirectives
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.services.MetaTestConfigurator
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.services.testInfo

class FirKaptClassfileAptSkipper(testServices: TestServices) : MetaTestConfigurator(testServices) {
    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(KaptTestDirectives)

    override fun shouldSkipTest(): Boolean {
        val methodName = testServices.testInfo.methodName
        return testServices.moduleStructure.allDirectives[KaptTestDirectives.SKIP_CLASSFILE_APT].any {
            it.substringBefore(':').trim() == methodName
        }
    }
}
