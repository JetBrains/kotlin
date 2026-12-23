/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.arguments

import org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException
import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics

/**
 * Applies the arguments of this KGP builder to the BTA operation arguments [builder],
 * which must implement the builder interface of [KgpCommonToolArgumentsBuilder.level].
 *
 * Arguments are set using canonical BTA keys. Arguments unavailable in the [compilerVersion] are skipped:
 * silently if their value is empty, otherwise reported via [reportDiagnostic]
 * as a single [KotlinToolingDiagnostics.KotlinCompilerArgumentsUnavailable] diagnostic.
 *
 * Command-line arguments recorded by [KgpCommonToolArgumentsBuilder.applyCommandLineArguments] are applied last,
 * at once in the order of the recorded calls, so they override typed arguments.
 *
 * @throws CompilerArgumentsParseException if the compiler rejects a typed argument value or the command-line arguments
 */
@OptIn(DelicateBuildToolsApi::class)
internal fun KgpCommonToolArgumentsBuilder.applyTo(
    builder: CommonToolArguments.Builder,
    compilerVersion: KotlinReleaseVersion,
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
) {
    val unavailableArguments = LinkedHashMap<BtaArgumentId, String>()
    for ((id, value) in typedValues) {
        val argumentLevel = level.levelByArgumentId(id)
        val key = argumentLevel.argumentKeyById(id)
        val availableSinceVersion = argumentLevel.availableSinceVersion(key)
        if (availableSinceVersion > compilerVersion) {
            if (!value.isEmptyValue) {
                unavailableArguments[id] = availableSinceVersion.toString()
            }
            continue
        }
        try {
            argumentLevel.set(builder, key, value.decode())
        } catch (e: IllegalStateException) {
            throw CompilerArgumentsParseException(
                "Failed to set compiler argument '$id': ${e.message}"
            )
        }
    }

    if (commandLineArguments.isNotEmpty()) {
        builder.applyCommandLineArguments(commandLineArguments)
    }

    if (unavailableArguments.isNotEmpty()) {
        reportDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsUnavailable(unavailableArguments, compilerVersion.toString()))
    }
}
