/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.frontend.fir.handlers

import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.LATEST_LV_DIFFERENCE
import org.jetbrains.kotlin.test.model.AfterAnalysisChecker
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.impl.RegisteredDirectivesParser
import org.jetbrains.kotlin.test.services.managedTestData
import org.jetbrains.kotlin.test.utils.lfDisabledTestDataFile
import org.jetbrains.kotlin.test.utils.withTestDataVariants
import java.io.File
import java.nio.file.NoSuchFileException
import kotlin.io.path.useLines

/**
 * Checks that the test data of a latest LV test and all its variants have the [LATEST_LV_DIFFERENCE] directive exactly when its
 * `.latestLV.kt` variant exists, so that a difference shows up in the test data itself. The directive is added and removed by hand, in
 * all these files, as they repeat the code of the test data: a new difference has to be checked, and the edit moves the lines of the
 * dumps of every test of the file.
 */
class LatestLVDifferenceChecker(testServices: TestServices) : AfterAnalysisChecker(testServices) {
    override fun check(thereWereFailures: Boolean) {
        val managedTestData = testServices.managedTestData ?: return
        val testData = managedTestData.baseTestDataFile
        // The variant as this run left it: `updateTestData` might have created or deleted it
        val variant = managedTestData.writeTargetFile
        val files = (testData.withTestDataVariants + testData.lfDisabledTestDataFile).filter(File::exists).distinct()
        val hasDirective = files.mapNotNull { file -> file.hasLatestLVDifferenceDirective()?.let { file to it } }
        val withDirective = hasDirective.filter { it.second }.map { it.first }
        val withoutDirective = hasDirective.filterNot { it.second }.map { it.first }
        val directive = "`// ${LATEST_LV_DIFFERENCE.name}`"
        val update = "then run `update` on the test again, so that all its tests update their dumps"
        when {
            variant.exists() && withoutDirective.isNotEmpty() -> testServices.assertions.fail {
                "`${variant.name}` differs from `${testData.name}` with the latest language version. Check that the difference is " +
                        "expected, add $directive to ${withoutDirective.names()}, $update"
            }

            !variant.exists() && withDirective.isNotEmpty() -> testServices.assertions.fail {
                "`${testData.name}` has no `${variant.name}`: remove $directive from ${withDirective.names()}, $update"
            }
        }
    }

    /**
     * `null` if the file no longer exists: another test of the file might have deleted its variant as redundant meanwhile.
     */
    private fun File.hasLatestLVDifferenceDirective(): Boolean? = try {
        toPath().useLines { lines -> lines.any { RegisteredDirectivesParser.parseDirective(it)?.name == LATEST_LV_DIFFERENCE.name } }
    } catch (_: NoSuchFileException) {
        null
    }

    private fun List<File>.names(): String = joinToString { "`${it.name}`" }
}
