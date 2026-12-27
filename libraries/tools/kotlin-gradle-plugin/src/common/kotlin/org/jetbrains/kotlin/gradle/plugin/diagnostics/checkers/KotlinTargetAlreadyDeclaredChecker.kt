/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers

import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectChecker
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectCheckerContext
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsCollector
import org.jetbrains.kotlin.gradle.plugin.mpp.CustomSdkTargetPreset
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinAndroidTargetPreset
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinMetadataTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTargetPreset

internal object KotlinTargetAlreadyDeclaredChecker : KotlinGradleProjectChecker {
    override suspend fun KotlinGradleProjectCheckerContext.runChecks(collector: KotlinToolingDiagnosticsCollector) {
        val targets = multiplatformExtension?.awaitTargets() ?: return
        val duplicatedTargets = targets
            .filter { it !is KotlinMetadataTarget }
            .groupBy {
                val preset = it.internal.targetPreset
                // Different SDKs are different targets, unless their libraries have the same variant.
                preset?.name to (preset as? CustomSdkTargetPreset)?.konanTarget?.klibTarget
            }
            .filterValues { it.size > 1 }

        for (targetsGroup in duplicatedTargets.values) {
            val targetDslFunctionName = targetsGroup.first()
                .targetDslFunctionName
                // skip targets without known dsl function such as external targets
                ?: continue

            when (targetsGroup.first().internal.targetPreset) {
                // For JS targets fire WARNING for now
                // FIXME: https://youtrack.jetbrains.com/issue/KT-59316/Deprecate-multiple-same-targets#focus=Comments-27-9992405.0-0
                is KotlinJsIrTargetPreset -> collector.report(diagnosticsContext,
                    KotlinToolingDiagnostics.KotlinTargetAlreadyDeclaredWarning(
                        targetDslFunctionName
                    )
                )
                else -> collector.report(diagnosticsContext,
                    KotlinToolingDiagnostics.KotlinTargetAlreadyDeclaredError(
                        targetDslFunctionName
                    )
                )
            }
        }
    }

    /**
     * DSL names are taken from [org.jetbrains.kotlin.gradle.dsl.KotlinTargetContainerWithPresetFunctions]
     */
    private val KotlinTarget.targetDslFunctionName
        get() = when (internal.targetPreset) {
            is KotlinJsIrTargetPreset -> "js"
            is KotlinAndroidTargetPreset -> "androidTarget"
            else -> internal.targetPreset?.name
        }
}
