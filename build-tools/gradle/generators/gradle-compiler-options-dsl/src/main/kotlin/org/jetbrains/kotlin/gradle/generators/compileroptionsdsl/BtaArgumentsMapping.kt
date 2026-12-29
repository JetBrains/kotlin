/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlin.reflect.full.companionObject
import kotlin.reflect.full.declaredMemberProperties

/*
 * Maps Gradle compiler options onto the keys of the Build Tools API (BTA) compiler arguments.
 *
 * The mapping is verified against the real BTA API classes by reflection, so the generator fails
 * (instead of producing code that does not compile or silently drops an option) if:
 * - an option has no BTA key,
 * - the BTA key is ambiguous within the builder hierarchy,
 * - the Gradle value cannot be converted to the value type of the BTA key.
 */

private const val BTA_ARGUMENTS_PACKAGE = "org.jetbrains.kotlin.buildtools.api.arguments"
internal const val BTA_EXPERIMENTAL_ARGUMENT_ANNOTATION = "$BTA_ARGUMENTS_PACKAGE.ExperimentalCompilerArgument"
private const val KGP_BTA_ARGUMENTS_PACKAGE = "org.jetbrains.kotlin.compilerRunner.btapi.arguments"

internal enum class BtaBuilderLevel(
    builderSimpleName: String,
    ownerSimpleNames: List<String>,
) {
    TOOL(
        "KgpCommonToolArgumentsBuilder",
        listOf("CommonToolArguments"),
    ),
    COMMON(
        "KgpCommonCompilerArgumentsBuilder",
        listOf("CommonCompilerArguments", "CommonToolArguments"),
    ),
    JVM(
        "KgpJvmCompilerArgumentsBuilder",
        listOf("JvmCompilerArguments", "CommonCompilerArguments", "CommonToolArguments"),
    ),
    JS_LINKING(
        "KgpJsLinkingArgumentsBuilder",
        listOf(
            "JsCompilerLinkingArguments",
            "JsCompilerArguments",
            "CommonJsAndWasmCompilerLinkingArguments",
            "CommonJsAndWasmArguments",
            "CommonKlibBasedArgumentsLinkingArguments",
            "CommonKlibBasedArguments",
            "CommonCompilerArguments",
            "CommonToolArguments",
        ),
    ),
    METADATA(
        "KgpMetadataArgumentsBuilder",
        listOf("MetadataArguments", "CommonCompilerArguments", "CommonToolArguments"),
    ),
    ;

    val builderType: String = "$KGP_BTA_ARGUMENTS_PACKAGE.$builderSimpleName"

    val keyOwners: List<Class<*>> by lazy {
        ownerSimpleNames.map { Class.forName("$BTA_ARGUMENTS_PACKAGE.$it") }
    }
}

/**
 * Returns the name of the BTA key (the constant in the companion of a BTA arguments interface)
 * for the compiler argument with the [argumentName] in the compiler arguments description.
 *
 * Must be kept in sync with `getOptionId()` of the BTA generator
 * (`compiler/build-tools/kotlin-build-tools-generator`), which is not accessible from this module.
 */
internal fun btaArgumentKeyName(argumentName: String): String =
    argumentName.uppercase().replace("-", "_").let {
        when {
            it.startsWith("XX") && it != "XX" -> it.replaceFirst("XX", "XX_")
            it.startsWith("X") && it != "X" -> it.replaceFirst("X", "X_")
            else -> it
        }
    }

internal class BtaKeyReference(
    /** Fully qualified name of the BTA arguments interface declaring the key. */
    val ownerType: String,
    val keyName: String,
    /** The `V` of the `...Argument<V>` type of the key. */
    val valueType: KType,
    /** Whether using the key requires an opt-in to [BTA_EXPERIMENTAL_ARGUMENT_ANNOTATION]. */
    val isExperimental: Boolean = false,
) {
    val qualifiedName: String get() = "$ownerType.$keyName"
}

internal sealed interface BtaValueConversion {
    /** The Gradle value is passed to BTA as is. */
    data object Direct : BtaValueConversion

    /** The Gradle value is a string looked up among the entries of the [btaEnumType] by `stringValue`. */
    data class ByStringValue(val btaEnumType: String) : BtaValueConversion
}

internal class BtaAssignment(val key: BtaKeyReference, val conversion: BtaValueConversion)

/**
 * Finds the BTA key [keyName] among the [keyOwners].
 *
 * @param description human-readable description of the Gradle option, used in failure messages.
 */
internal fun findBtaKey(description: String, keyName: String, keyOwners: List<Class<*>>): BtaKeyReference {
    val candidates = keyOwners.mapNotNull { owner ->
        val property = owner.kotlin.companionObject?.declaredMemberProperties?.singleOrNull { it.name == keyName }
            ?: return@mapNotNull null
        BtaKeyReference(
            owner.name,
            keyName,
            property.returnType.arguments.single().type!!,
            isExperimental = property.annotations.any { it.annotationClass.java.name == BTA_EXPERIMENTAL_ARGUMENT_ANNOTATION },
        )
    }
    return when (candidates.size) {
        1 -> candidates.single()
        0 -> error(
            "$description has no BTA key '$keyName' in ${keyOwners.joinToString { it.simpleName }}. " +
                    "Add the argument to the BTA arguments or exclude the Gradle option from the BTA sync."
        )
        else -> error("$description has an ambiguous BTA key '$keyName': ${candidates.joinToString { it.ownerType }}")
    }
}

/**
 * Finds the BTA key for the compiler argument [argumentName] and checks that [gradleType] can be converted to its value.
 *
 * @param gradleType type of the Gradle property value, without nullability.
 * @param gradleNullable whether the Gradle value may be absent.
 * @param gradleStringValues for options represented in the BTA as enums: all string values the Gradle option can have.
 * Null for options, which are passed to BTA as is.
 */
internal fun resolveBtaAssignment(
    description: String,
    argumentName: String,
    keyOwners: List<Class<*>>,
    gradleType: KType,
    gradleNullable: Boolean,
    gradleStringValues: List<String>?,
): BtaAssignment {
    val key = findBtaKey(description, btaArgumentKeyName(argumentName), keyOwners)
    return BtaAssignment(key, planBtaConversion(description, key, gradleType, gradleNullable, gradleStringValues))
}

private fun planBtaConversion(
    description: String,
    key: BtaKeyReference,
    gradleType: KType,
    gradleNullable: Boolean,
    gradleStringValues: List<String>?,
): BtaValueConversion {
    val btaType = key.valueType
    if (gradleNullable && !btaType.isMarkedNullable) {
        error("$description may be unset, but the value of BTA key ${key.qualifiedName} is not nullable (${btaType}).")
    }

    if (gradleStringValues == null) {
        if (!sameType(gradleType, btaType)) {
            error("$description of type $gradleType cannot be converted to the type $btaType of BTA key ${key.qualifiedName}.")
        }
        return BtaValueConversion.Direct
    }

    val btaEnum = (btaType.classifier as? KClass<*>)?.java?.takeIf { it.isEnum }
        ?: error("$description has a fixed set of string values, but the type $btaType of BTA key ${key.qualifiedName} is not an enum.")
    val btaStringValues = btaEnum.enumConstants.map { btaEnum.getMethod("getStringValue").invoke(it) as String }.toSet()
    val unsupportedValues = gradleStringValues.filterNot { it in btaStringValues }
    if (unsupportedValues.isNotEmpty()) {
        error(
            "$description has values $unsupportedValues, which are not available in ${btaEnum.name} " +
                    "(${btaStringValues}) of BTA key ${key.qualifiedName}."
        )
    }
    return BtaValueConversion.ByStringValue(btaEnum.name)
}

private fun sameType(gradleType: KType, btaType: KType): Boolean {
    if (gradleType.classifier != btaType.classifier) return false
    if (gradleType.arguments.size != btaType.arguments.size) return false
    return gradleType.arguments.zip(btaType.arguments).all { argumentPair ->
        val gradleArgumentType = argumentPair.first.type
        val btaArgumentType = argumentPair.second.type
        gradleArgumentType != null && btaArgumentType != null && sameType(gradleArgumentType, btaArgumentType)
    }
}

/**
 * Returns the values of the string [accessor] property for all entries of the Gradle enum [enumType],
 * e.g. `target` for `JvmTarget`.
 */
internal fun gradleEnumStringValues(enumType: Class<*>, accessor: String): List<String> {
    require(enumType.isEnum) { "$enumType is not an enum" }
    val getter = enumType.getMethod("get" + accessor.replaceFirstChar { it.uppercase() })
    return enumType.enumConstants.map { getter.invoke(it) as String }
}
