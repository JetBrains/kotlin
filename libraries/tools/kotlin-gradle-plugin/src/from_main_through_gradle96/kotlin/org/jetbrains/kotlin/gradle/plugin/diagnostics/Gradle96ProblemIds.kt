/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.problems.ProblemGroup
import org.gradle.api.problems.ProblemId
import org.jetbrains.kotlin.gradle.utils.decamelize
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly

internal val ToolingDiagnostic.gradle96ProblemId: ProblemId
    get() = createProblemId(id.decamelize(), name, group.toProblemGroup())

internal val CompilerDiagnostic.gradle96ProblemId: ProblemId
    get() = createProblemId(
        severity.resolvedProblemId(diagnosticId),
        severity.resolvedDisplayName(diagnosticId),
        severity.toDiagnosticGroup().toProblemGroup(),
    )

private fun createProblemId(name: String, displayName: String, group: ProblemGroup): ProblemId =
    ProblemId.create(name, displayName, group)

private fun DiagnosticGroup.toProblemGroup(): ProblemGroup = ProblemGroup.create(
    groupId.toLowerCaseAsciiOnly(),
    displayName,
    parent?.toProblemGroup()
)
