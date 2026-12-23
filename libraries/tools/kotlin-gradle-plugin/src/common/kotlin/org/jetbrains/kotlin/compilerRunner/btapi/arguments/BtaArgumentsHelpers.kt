/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.arguments

import org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException
import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments as CliCommonToolArguments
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
 * @throws CompilerArgumentsParseException if the compiler rejects a typed argument value or the command-line arguments
 */
@OptIn(DelicateBuildToolsApi::class)
internal fun KgpCommonToolArgumentsBuilder.applyTo(
    builder: CommonToolArguments.Builder,
    compilerVersion: KotlinReleaseVersion,
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
) {
    val unavailableArguments = LinkedHashMap<BtaArgumentId, String>()
    val typedArrayArgumentsAsCommandLine = ArrayList<String>()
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
        if (value.isNonEmptyArrayValue && commandLineArguments.isNotEmpty() && isCliAccumulatingArgument(cliArgumentsClass, id)) {
            val cliArgument = cliArgument(cliArgumentsClass, id)
            val cliNames = cliArgument?.allNames.orEmpty()
            if (cliArgument != null && commandLineArguments.any { it.substringBefore('=') in cliNames }) {
                value.arrayElements.mapTo(typedArrayArgumentsAsCommandLine) { "${cliArgument.value}=$it" }
                continue
            }
        }
        argumentLevel.setWrappingErrors(builder, id, key, value.decode())
    }

    if (commandLineArguments.isNotEmpty()) {
        // The compiler CLI accumulates repeated array arguments within one batch. This keeps current KGP behavior of merging,
        // for example, opt-ins configured both via DSL and freeCompilerArgs, without the compiler reporting the argument
        // as passed multiple times, which would happen if the typed value was set before or after the command-line arguments.
        builder.applyCommandLineArguments(typedArrayArgumentsAsCommandLine + commandLineArguments)
    }

    if (unavailableArguments.isNotEmpty()) {
        reportDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsUnavailable(unavailableArguments, compilerVersion.toString()))
    }
}

/**
 * The compiler CLI arguments class corresponding to [KgpCommonToolArgumentsBuilder.level].
 *
 * It is used to find out how the compiler CLI handles repeated occurrences of an argument.
 */
private val KgpCommonToolArgumentsBuilder.cliArgumentsClass: Class<out CliCommonToolArguments>
    get() = when (level) {
        BtaArgumentLevel.JVM -> K2JVMCompilerArguments::class.java
        else -> error("Merging typed arguments with command-line arguments is not supported for $level arguments yet")
    }

private val BtaArgumentValue.isNonEmptyArrayValue: Boolean
    get() = when (this) {
        is BtaArgumentValue.ListValue -> values.isNotEmpty()
        is BtaArgumentValue.StringArrayValue -> values.isNotEmpty()
        is BtaArgumentValue.Plain, is BtaArgumentValue.PathValue -> false
    }

private val BtaArgumentValue.arrayElements: List<Any?>
    get() = when (val decoded = decode()) {
        is List<*> -> decoded
        is Array<*> -> decoded.asList()
        else -> error("Expected an array argument value, got $decoded")
    }

private fun BtaArgumentLevel.setWrappingErrors(
    builder: CommonToolArguments.Builder,
    id: BtaArgumentId,
    key: Any,
    value: Any?,
) {
    try {
        set(builder, key, value)
    } catch (e: IllegalStateException) {
        throw CompilerArgumentsParseException("Failed to set compiler argument '$id': ${e.message}")
    }
}
