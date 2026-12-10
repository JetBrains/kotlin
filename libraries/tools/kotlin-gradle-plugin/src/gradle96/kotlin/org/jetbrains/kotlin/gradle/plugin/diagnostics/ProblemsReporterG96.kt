/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.model.ObjectFactory
import org.gradle.api.problems.ProblemId
import org.gradle.api.problems.Problems
import org.jetbrains.kotlin.gradle.utils.newInstance
import javax.inject.Inject

/**
 * Reports diagnostics into the KGP-defined problem groups,
 * as the Gradle predefined problem groups are only available since Gradle 9.9.
 */
internal abstract class ProblemsReporterG96 @Inject constructor(
    problems: Problems
) : BaseProblemsReporter(problems) {

    override fun ToolingDiagnostic.problemId(): ProblemId = gradle96ProblemId

    class Factory : ProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): ProblemsReporter = objects.newInstance<ProblemsReporterG96>()
    }
}
