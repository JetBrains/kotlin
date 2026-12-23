/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.arguments

import org.jetbrains.kotlin.cli.common.arguments.Argument
import org.jetbrains.kotlin.cli.common.arguments.ArgumentField
import org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments
import org.jetbrains.kotlin.cli.common.arguments.getArgumentsInfo
import org.jetbrains.kotlin.cli.common.arguments.resolvedDelimiter
import java.lang.reflect.InvocationTargetException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * Sets the typed values of this KGP builder to the corresponding properties of the compiler CLI [arguments].
 *
 * Command-line arguments recorded by [KgpCommonToolArgumentsBuilder.applyCommandLineArguments] are not applied.
 *
 * @throws IllegalArgumentException if an argument has no corresponding CLI property or its value cannot be converted
 */
internal fun KgpCommonToolArgumentsBuilder.setTypedValuesTo(arguments: CommonToolArguments) {
    // Approach uses reflection as such conversion should only happen when project is being imported using old IDEA version (2023.x)
    // and slowing perf in such a case is fine
    val argumentFields = argumentFieldsByBtaId(arguments.javaClass)
    for ((id, value) in typedValues) {
        val argumentField = argumentFields[id]
            ?: throw IllegalArgumentException(
                "Compiler argument '$id' has no corresponding property in ${arguments.javaClass.simpleName}"
            )
        val cliValue = argumentField.toCliValue(id, value.decode())
        try {
            argumentField.setter.invoke(arguments, cliValue)
        } catch (e: InvocationTargetException) {
            throw IllegalArgumentException("Failed to set compiler argument '$id' to '$cliValue'", e.targetException)
        }
    }
}

/**
 * Returns the ID of the Build Tools API argument for the compiler CLI argument with [cliArgumentName] (e.g. `-Xfriend-paths`).
 */
internal fun btaArgumentId(cliArgumentName: String): BtaArgumentId =
    cliArgumentName.removePrefix("-").uppercase().replace("-", "_").let {
        when {
            it.startsWith("XX") && it != "XX" -> it.replaceFirst("XX", "XX_")
            it.startsWith("X") && it != "X" -> it.replaceFirst("X", "X_")
            else -> it
        }
    }

/**
 * Checks whether the compiler CLI accumulates the values of the argument [id] given several times
 * (the CLI property is an array), as opposed to the last occurrence winning (e.g. `-classpath`).
 *
 * @param argumentsClass the compiler CLI arguments class the argument [id] belongs to
 */
internal fun isCliAccumulatingArgument(argumentsClass: Class<out CommonToolArguments>, id: BtaArgumentId): Boolean =
    argumentFieldsByBtaId(argumentsClass)[id]?.setter?.parameterTypes?.singleOrNull() == Array<String>::class.java

/**
 * Returns the compiler CLI argument of the Build Tools API argument [id], or `null` if there is no such CLI argument.
 *
 * @param argumentsClass the compiler CLI arguments class the argument [id] belongs to
 */
internal fun cliArgument(argumentsClass: Class<out CommonToolArguments>, id: BtaArgumentId): Argument? =
    argumentFieldsByBtaId(argumentsClass)[id]?.argument

/**
 * All the names the compiler CLI recognizes this argument by: the name itself (e.g. `-opt-in`),
 * and also its short name and deprecated name (e.g. `-Xopt-in`) if the argument has them.
 */
internal val Argument.allNames: Set<String>
    get() = setOf(value, shortName, deprecatedName).filterTo(LinkedHashSet()) { it.isNotEmpty() }

private val argumentFieldsCache = ConcurrentHashMap<Class<*>, Map<BtaArgumentId, ArgumentField>>()

private fun argumentFieldsByBtaId(argumentsClass: Class<out CommonToolArguments>): Map<BtaArgumentId, ArgumentField> =
    argumentFieldsCache.getOrPut(argumentsClass) {
        val result = HashMap<BtaArgumentId, ArgumentField>()
        // The map contains a field under each of its names, so the fields are deduplicated
        for (argumentField in getArgumentsInfo(argumentsClass).cliArgNameToArguments.values.distinct()) {
            val id = btaArgumentId(argumentField.argument.value)
            val previous = result.put(id, argumentField)
            check(previous == null || previous == argumentField) {
                "Compiler arguments '${previous?.argument?.value}' and '${argumentField.argument.value}' " +
                        "of ${argumentsClass.simpleName} have the same Build Tools API id '$id'"
            }
        }
        result
    }

private fun ArgumentField.toCliValue(id: BtaArgumentId, value: Any?): Any? {
    val cliType = setter.parameterTypes.single()
    fun unsupported(): Nothing = throw IllegalArgumentException(
        "Value '$value' of compiler argument '$id' cannot be converted to the type ${cliType.simpleName} " +
                "of compiler argument '${argument.value}'"
    )

    if (value == null) {
        if (cliType.isPrimitive) unsupported()
        return null
    }
    return when (cliType) {
        Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> value as? Boolean ?: unsupported()
        String::class.java -> value.toCliString() ?: when (value) {
            is List<*> -> {
                val delimiter = argument.resolvedDelimiter ?: unsupported()
                value.joinToString(delimiter) { it.toCliString() ?: unsupported() }
            }
            else -> unsupported()
        }
        Array<String>::class.java -> when (value) {
            is List<*> -> value.map { it.toCliString() ?: unsupported() }.toTypedArray()
            is Array<*> -> value.map { it.toCliString() ?: unsupported() }.toTypedArray()
            else -> unsupported()
        }
        else -> unsupported()
    }
}

private fun Any?.toCliString(): String? = when (this) {
    is String -> this
    is Int -> toString()
    is Path -> toString()
    // Build Tools API enums expose their command-line form as 'stringValue'
    is Enum<*> -> javaClass.methods.singleOrNull { it.name == "getStringValue" && it.parameterCount == 0 }?.invoke(this) as? String
    else -> null
}
