/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("SpellCheckingInspection", "unused")

package org.jetbrains.kotlin.buildtools.internal.arguments

import org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.cli.common.arguments.Argument
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.ArgumentLifecycleStatus
import org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments
import org.jetbrains.kotlin.cli.common.arguments.getArgumentsInfo
import org.jetbrains.kotlin.cli.common.arguments.reportCliArgumentNonFatalDiagnostics
import org.jetbrains.kotlin.cli.common.generateLifecycleWarning
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.config.KotlinCompilerVersion
import java.nio.file.Path
import kotlin.reflect.KProperty
import kotlin.reflect.jvm.javaField

/**
 * Reports the usages of the restricted arguments.
 *
 * @param phase the compiler phase performed by the operation the arguments are used by, if it is known.
 * The violations of the arguments restricted only in a different phase are not reported.
 */
internal fun CommonToolArgumentsImpl.reportRestrictedViolations(logger: KotlinLogger, phase: CompilerPhase? = null) {
    for (violation in restrictedArgViolations) {
        val violationPhase = violation.phase
        if (violationPhase != null && phase != null && violationPhase != phase) continue
        when (violation) {
            is RestrictedArgViolation.Error -> throw CompilerArgumentsParseException(violation.message)
            is RestrictedArgViolation.Warning -> logger.warn(violation.message)
        }
    }
}

internal fun CommonToolArgumentsImpl.hasValidationErrors(): Boolean =
    argumentValidationErrors.isNotEmpty()

internal fun CommonToolArgumentsImpl.reportValidationErrors(logger: KotlinLogger) {
    for (error in argumentValidationErrors) {
        logger.error(error)
    }
}

/**
 * Replays the warnings that the CLI compiler would produce while parsing its arguments (like, for example,
 * an argument passed multiple times, an unknown argument, a deprecated argument name, a removed argument) onto [collector].
 *
 * The compiler cannot report them itself here: the arguments instance it receives is rebuilt from the Build Tools API
 * argument model.
 */
internal fun CommonToolArgumentsImpl.reportArgumentParseWarnings(
    collector: MessageCollector,
    finalArguments: CommonToolArguments,
) {
    if (argumentParseDiagnostics.isEmpty()) return
    val arguments = argumentParseDiagnostics.buildReportableArguments(finalArguments) ?: return
    collector.reportCliArgumentNonFatalDiagnostics(arguments)
    // `REMOVED_CLI_ARG` is reported by the compiler out of `explicitArguments`, but a removed argument has no property
    // on the arguments class, so it can never reach the compiler through the Build Tools API argument model.
    for (field in arguments.explicitArguments.keys) {
        if (field.status != ArgumentLifecycleStatus.REMOVED) continue
        val message = field.generateLifecycleWarning(forExtraHelp = false)?.first ?: continue
        collector.report(CompilerMessageSeverity.STRONG_WARNING, message)
    }
}

internal fun Path.absolutePathStringOrThrow(): String = toFile().absolutePath

/**
 * Returns `null` if the loaded kotlin-build-tools-api has no such entry, which happens when it is older than the implementation.
 */
internal inline fun <reified T : Enum<T>> Enum<*>.toApiEnumOrNull(): T? =
    enumValues<T>().firstOrNull { it.name == name }

internal inline fun <reified T : Enum<T>> Enum<*>.toApiEnum(): T =
    toApiEnumOrNull<T>()
        ?: throw CompilerArgumentsParseException(
            "Value '$name' of ${T::class.simpleName} is not available in the loaded kotlin-build-tools-api; " +
                    "it exists in kotlin-build-tools-impl ${KotlinCompilerVersion.VERSION}."
        )

internal inline fun <reified T : Enum<T>> Enum<*>.toImplEnum(): T =
    enumValues<T>().firstOrNull { it.name == name }
        ?: throw CompilerArgumentsParseException(
            "Value '$name' of ${T::class.simpleName} is not supported by " +
                    "kotlin-build-tools-impl ${KotlinCompilerVersion.VERSION}."
        )

internal fun <T> Array<out T>?.toListOrEmpty(): List<T> = this?.toList() ?: emptyList()

internal fun <T, R> Array<out T>?.mapOrEmpty(transform: (T) -> R): List<R> = this?.map(transform) ?: emptyList()

internal fun Array<String>.checkNoneContains(other: CharSequence) {
    asList().checkNoneContains(other)
}

internal fun List<String>.checkNoneContains(other: CharSequence) {
    val invalidItem = firstOrNull { it.contains(other) }
    if (invalidItem != null) {
        throw CompilerArgumentsParseException(
            "Invalid character '${other}' found in argument '$invalidItem'. " +
                    "This character is currently not supported in this context. " +
                    "If you need its support, please let us know: https://youtrack.jetbrains.com/issue/KT-85553"
        )
    }
}

internal fun checkCaseMatches(
    restrictedArgViolations: MutableList<RestrictedArgViolation>,
    argument: KProperty<*>,
    stringValue: String,
    passedValue: String,
) {
    if (stringValue == passedValue) return
    else {
        val argumentName = argument.javaField?.getAnnotation(Argument::class.java)?.value!!
        restrictedArgViolations.add(RestrictedArgViolation.Warning("Case mismatch for $argumentName: expected '$stringValue', got '$passedValue'. This will become an error in Kotlin compiler version 2.6.0"))
    }
}

internal fun populateExplicitArguments(arguments: CommonToolArguments) {
    val argumentsInfo = getArgumentsInfo(arguments.javaClass)

    arguments.explicitArguments = buildMap {
        for (argumentField in argumentsInfo.cliArgNameToArguments.values) {
            val actualValue = argumentField.getter.invoke(arguments)
            val defaultValue = argumentsInfo.getDefaultValue(argumentField)

            val isDefaultValue = if (actualValue is Array<*>) {
                actualValue.contentEquals(defaultValue as Array<*>)
            } else {
                actualValue == defaultValue
            }

            if (!isDefaultValue) {
                this[argumentField] = listOf(actualValue)
            }
        }
    }
}

internal fun handleCustomPluginArguments(btaArguments: CommonCompilerArgumentsImpl, compilerArgs: CommonCompilerArguments) {
    val explicitArgumentNames = compilerArgs.explicitArguments.keys.map { it.argument.value }
    if (setOf("-Xplugin", "-P", "-Xcompiler-plugin-order").any { it in explicitArgumentNames }) {
        btaArguments.compilerPlugins = emptyList()
    } else {
        compilerArgs.pluginClasspaths = emptyArray()
        compilerArgs.pluginOptions = emptyArray()
        compilerArgs.pluginOrderConstraints = emptyArray()
    }
}
