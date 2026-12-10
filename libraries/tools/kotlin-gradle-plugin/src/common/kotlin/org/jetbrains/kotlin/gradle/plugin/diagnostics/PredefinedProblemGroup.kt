/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

/**
 * Gradle predefined Problems API group into which a [ToolingDiagnostic] is reported on Gradle 9.9+.
 *
 * Intentionally does not reference Gradle types, so it can be used by all plugin variants.
 *
 * See https://docs.gradle.org/current/userguide/reporting_problems.html#sec:predefined_problem_groups
 */
internal enum class PredefinedProblemGroup {
    /** `Gradle > Build Definition` */
    BUILD_DEFINITION,

    /** `Gradle > Build Logic` */
    BUILD_LOGIC,

    /** `Gradle > Invocation` */
    INVOCATION,

    /** `Compilation > Kotlin` */
    COMPILATION_KOTLIN,

    /** `Dependencies > Declaration` */
    DEPENDENCIES_DECLARATION,

    /** `Dependencies > Graph Resolution` */
    DEPENDENCIES_GRAPH_RESOLUTION,

    /** `Dependencies > Artifact Resolution` */
    DEPENDENCIES_ARTIFACT_RESOLUTION,

    /** `Dependencies > Locking` */
    DEPENDENCIES_LOCKING,

    /** `Delivery > Publishing` */
    DELIVERY_PUBLISHING,

    /** `Packaging > Signing` */
    PACKAGING_SIGNING,

    /** `Packaging > Native Linking` */
    PACKAGING_NATIVE_LINKING,

    /** `Packaging > Distributions` */
    PACKAGING_DISTRIBUTIONS,

    /** `Verification > Testing` */
    VERIFICATION_TESTING,

    /** `Verification > Code Quality` */
    VERIFICATION_CODE_QUALITY,

    /** `Provisioning > Tools and Toolchains` */
    PROVISIONING_TOOLS_AND_TOOLCHAINS,

    /** `Others > Xcode` */
    OTHERS_XCODE,

    /**
     * `Others > Deprecation`
     *
     * `Gradle > Deprecation` is reserved for Gradle's own deprecations and is not available for plugins.
     */
    OTHERS_DEPRECATION,
}

internal val DiagnosticGroup.defaultPredefinedProblemGroup: PredefinedProblemGroup
    get() = when (this) {
        is DiagnosticGroup.Compiler -> PredefinedProblemGroup.COMPILATION_KOTLIN
        DiagnosticGroup.Kgp.Deprecation -> PredefinedProblemGroup.OTHERS_DEPRECATION
        else -> PredefinedProblemGroup.BUILD_DEFINITION
    }
