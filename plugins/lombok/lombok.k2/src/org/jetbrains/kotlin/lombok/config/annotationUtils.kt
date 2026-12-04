/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.config

import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.findArgumentByName
import org.jetbrains.kotlin.fir.declarations.getStringArgument
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.references.impl.FirSimpleNamedReference
import org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol
import org.jetbrains.kotlin.name.Name

@DirectDeclarationsAccess
fun FirAnnotation?.getAccessLevel(field: Name, defaultAccessLevel: AccessLevel = AccessLevel.PUBLIC): AccessLevel {
    return getArgumentAsString(field)?.let { arg -> AccessLevel.entries.find { it.name == arg } } ?: defaultAccessLevel
}

@DirectDeclarationsAccess
private fun FirAnnotation?.getArgumentAsString(field: Name): String? {
    val argument = this?.findArgumentByName(field) ?: return null
    return when (argument) {
        is FirLiteralExpression -> argument.value as? String
        is FirEnumEntryDeserializedAccessExpression -> argument.enumEntryName.identifier
        is FirQualifiedAccessExpression -> {
            @OptIn(UnsafeExpressionUtility::class)
            val symbol = argument.toResolvedCallableSymbolUnsafe()
            if (symbol is FirEnumEntrySymbol) {
                symbol.callableId.callableName.identifier
            } else {
                (argument.calleeReference as? FirSimpleNamedReference)?.name?.identifier
            }
        }
        else -> null
    }
}

fun FirAnnotation.getNonBlankStringArgument(name: Name): String? =
    getStringArgument(name)?.let { stringArgument -> stringArgument.trim().takeIf { it.isNotEmpty() } }

object LombokConfigNames {
    val VALUE: Name = Name.identifier("value")
    val FLUENT: Name = Name.identifier("fluent")
    val CHAIN: Name = Name.identifier("chain")
    val PREFIX: Name = Name.identifier("prefix")
    val ACCESS: Name = Name.identifier("access")
    val STATIC_NAME: Name = Name.identifier("staticName")
    val STATIC_CONSTRUCTOR: Name = Name.identifier("staticConstructor")
    val FORCE: Name = Name.identifier("force")
    val LEVEL: Name = Name.identifier("level")
    val MAKE_FINAL: Name = Name.identifier("makeFinal")

    val BUILDER_CLASS_NAME: Name = Name.identifier("builderClassName")
    val BUILD_METHOD_NAME: Name = Name.identifier("buildMethodName")
    val BUILDER_METHOD_NAME: Name = Name.identifier("builderMethodName")
    val TO_BUILDER: Name = Name.identifier("toBuilder")
    val SETTER_PREFIX: Name = Name.identifier("setterPrefix")
    val IGNORE_NULL_COLLECTIONS: Name = Name.identifier("ignoreNullCollections")
    val TOPIC: Name = Name.identifier("topic")

    const val ACCESSORS_FLUENT_CONFIG = "lombok.accessors.fluent"
    const val ACCESSORS_CHAIN_CONFIG = "lombok.accessors.chain"
    const val ACCESSORS_PREFIX_CONFIG = "lombok.accessors.prefix"
    const val GETTER_NO_IS_PREFIX_CONFIG = "lombok.getter.noIsPrefix"
    const val BUILDER_CLASS_NAME_CONFIG = "lombok.builder.className"
    const val BUILDER_FLAG_USAGE_CONFIG = "lombok.builder.flagUsage"
    const val SUPER_BUILDER_FLAG_USAGE_CONFIG = "lombok.superBuilder.flagUsage"
    const val SINGULAR_AUTO_CONFIG = "lombok.singular.auto"
    const val SINGULAR_USE_GUAVA_CONFIG = "lombok.singular.useGuava"
    const val LOG_FIELD_NAME_CONFIG = "lombok.log.fieldName"
    const val LOG_FIELD_IS_STATIC_CONFIG = "lombok.log.fieldIsStatic"
    const val LOG_FLAG_USAGE_CONFIG = "lombok.log.flagUsage"
    const val JAVA_UTIL_LOG_FLAG_USAGE_CONFIG = "lombok.log.javaUtilLogging.flagUsage"
    const val SLF4J_LOG_FLAG_USAGE_CONFIG = "lombok.log.slf4j.flagUsage"
    const val LOG4J_LOG_FLAG_USAGE_CONFIG = "lombok.log.log4j.flagUsage"
    const val COMMONS_LOG_FLAG_USAGE_CONFIG = "lombok.log.apacheCommons.flagUsage"
    const val FLOGGER_LOG_FLAG_USAGE_CONFIG = "lombok.log.flogger.flagUsage"
    const val JBOSS_LOG_FLAG_USAGE_CONFIG = "lombok.log.jbossLog.flagUsage"
    const val LOG4J2_LOG_FLAG_USAGE_CONFIG = "lombok.log.log4j2.flagUsage"
    const val XSLF4J_LOG_FLAG_USAGE_CONFIG = "lombok.log.xslf4j.flagUsage"

    val INCLUDE_FIELD_NAMES: Name = Name.identifier("includeFieldNames")
    val CALL_SUPER: Name = Name.identifier("callSuper")
    val DO_NOT_USE_GETTERS: Name = Name.identifier("doNotUseGetters")
    val ONLY_EXPLICITLY_INCLUDED: Name = Name.identifier("onlyExplicitlyIncluded")
    val EXCLUDE: Name = Name.identifier("exclude")
    val ON_CONSTRUCTOR: Name = Name.identifier("onConstructor")
    val OF: Name = Name.identifier("of")
    val CACHE_STRATEGY: Name = Name.identifier("cacheStrategy")
    val ON_PARAM: Name = Name.identifier("onParam")
    val REPLACES: Name = Name.identifier("replaces")
    val INCLUDE_NAME: Name = Name.identifier("name")
    val INCLUDE_RANK: Name = Name.identifier("rank")

    const val TO_STRING_INCLUDE_FIELD_NAMES_CONFIG = "lombok.toString.includeFieldNames"
    const val TO_STRING_CALL_SUPER_CONFIG = "lombok.toString.callSuper"
    const val TO_STRING_DO_NOT_USE_GETTERS_CONFIG = "lombok.toString.doNotUseGetters"
    const val TO_STRING_ONLY_EXPLICITLY_INCLUDED_CONFIG = "lombok.toString.onlyExplicitlyIncluded"
    const val TO_STRING_FLAG_USAGE_CONFIG = "lombok.toString.flagUsage"

    const val EQUALS_AND_HASH_CODE_CALL_SUPER_CONFIG = "lombok.equalsAndHashCode.callSuper"
    const val EQUALS_AND_HASH_CODE_DO_NOT_USE_GETTERS_CONFIG = "lombok.equalsAndHashCode.doNotUseGetters"
    const val EQUALS_AND_HASH_CODE_ONLY_EXPLICITLY_INCLUDED_CONFIG = "lombok.equalsAndHashCode.onlyExplicitlyIncluded"
    const val EQUALS_AND_HASH_CODE_FLAG_USAGE_CONFIG = "lombok.equalsAndHashCode.flagUsage"

    /** Covers every `@XArgsConstructor` at once, the way `lombok.log.flagUsage` covers every log annotation. */
    const val ANY_CONSTRUCTOR_FLAG_USAGE_CONFIG = "lombok.anyConstructor.flagUsage"
    const val NO_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG = "lombok.noArgsConstructor.flagUsage"
    const val ALL_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG = "lombok.allArgsConstructor.flagUsage"
    const val REQUIRED_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG = "lombok.requiredArgsConstructor.flagUsage"

    const val FIELD_DEFAULTS_PRIVATE = "lombok.fieldDefaults.defaultPrivate"
    const val FIELD_DEFAULTS_FINAL = "lombok.fieldDefaults.defaultFinal"
}

enum class FlagUsageValue {
    Warning,
    Error,
}

/**
 * Shared between `@ToString` and `@EqualsAndHashCode` because both annotations expose a `callSuper`
 * boolean argument plus a `lombok.<feature>.callSuper` config that can be `call`/`skip`/`warn`.
 */
enum class CallSuperMode {
    Skip,
    Call,
    Warn,
}
