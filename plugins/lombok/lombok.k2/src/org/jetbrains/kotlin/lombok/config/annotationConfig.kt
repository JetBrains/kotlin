/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.config

import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirVariable
import org.jetbrains.kotlin.fir.declarations.getBooleanArgument
import org.jetbrains.kotlin.fir.declarations.getCompilerRequiredAnnotationByClassId
import org.jetbrains.kotlin.fir.declarations.getStringArgument
import org.jetbrains.kotlin.fir.declarations.getStringArrayArgument
import org.jetbrains.kotlin.fir.declarations.utils.isStatic
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.unexpandedClassId
import org.jetbrains.kotlin.fir.java.declarations.FirJavaField
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.lombok.generators.hasJavaOrigin
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ACCESS
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILDER_CLASS_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILDER_CLASS_NAME_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILDER_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.SUPER_BUILDER_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.SINGULAR_AUTO_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.SINGULAR_USE_GUAVA_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILDER_METHOD_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILD_METHOD_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.CHAIN
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ACCESSORS_CHAIN_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.LOG_FIELD_IS_STATIC_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.LOG_FIELD_NAME_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.FLUENT
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ACCESSORS_FLUENT_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.IGNORE_NULL_COLLECTIONS
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.GETTER_NO_IS_PREFIX_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.PREFIX
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ACCESSORS_PREFIX_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.SETTER_PREFIX
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.STATIC_CONSTRUCTOR
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.STATIC_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.FORCE
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.CALL_SUPER
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.COMMONS_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.FLOGGER_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.JBOSS_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.LOG4J2_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.XSLF4J_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.INCLUDE_FIELD_NAMES
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.JAVA_UTIL_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.LOG4J_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ONLY_EXPLICITLY_INCLUDED
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.SLF4J_LOG_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TO_STRING_CALL_SUPER_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TO_STRING_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TO_STRING_INCLUDE_FIELD_NAMES_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TO_STRING_ONLY_EXPLICITLY_INCLUDED_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TOPIC
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TO_BUILDER
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.VALUE
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations.ConeLombokAnnotation
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.EQUALS_AND_HASH_CODE_CALL_SUPER_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.EQUALS_AND_HASH_CODE_DO_NOT_USE_GETTERS_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.EQUALS_AND_HASH_CODE_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ANY_CONSTRUCTOR_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.NO_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ALL_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.REQUIRED_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.EQUALS_AND_HASH_CODE_ONLY_EXPLICITLY_INCLUDED_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.FIELD_DEFAULTS_PRIVATE
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.FIELD_DEFAULTS_FINAL
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.LEVEL
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.MAKE_FINAL
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TO_STRING_DO_NOT_USE_GETTERS_CONFIG
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.UTILITY_CLASS_FLAG_USAGE_CONFIG
import org.jetbrains.kotlin.lombok.generators.containsExplicitConstructor
import org.jetbrains.kotlin.lombok.generators.equalWhenResolved
import org.jetbrains.kotlin.lombok.generators.primaryConstructorParameters
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.runIf

/*
 * Lombok has two ways of configuration - lombok.config file and directly in annotations. Annotations has priority.
 * Not all things can be configured in annotations
 * So to make things easier I put all configuration in 'annotations' classes, but populate them from config too. So far it allows
 * keeping processors' code unaware about configuration origin.
 */

/**
 * [alternativeClassIds] are other locations of the same annotation, e.g., `lombok.experimental.SuperBuilder`
 * besides `lombok.SuperBuilder`; [classId] is looked up first.
 */
abstract class ConeAnnotationCompanion<T : ConeLombokAnnotation>(
    val classId: ClassId,
    val alternativeClassIds: List<ClassId> = emptyList(),
) {
    abstract fun extract(annotation: FirAnnotation, session: FirSession): T

    fun getOrNull(symbol: FirBasedSymbol<*>, session: FirSession): T? {
        val annotation = symbol.getCompilerRequiredAnnotationByClassId(classId)
            ?: alternativeClassIds.firstNotNullOfOrNull { symbol.getCompilerRequiredAnnotationByClassId(it) }
        return annotation?.let { this.extract(it, session) }
    }
}

fun parseFlagUsage(config: LombokConfig, key: String): FlagUsageValue? {
    return config.getString(key)
        ?.let { str -> FlagUsageValue.entries.find { it.name.equals(str, ignoreCase = true) } }
}

/**
 * The `lombok.<feature>.callSuper` mode configured under [configKey], falling back to [default] when the key is
 * absent or holds something unrecognizable, exactly as Lombok falls back. The default differs per feature: `warn`
 * for `@EqualsAndHashCode`, whose supercall decides whether two instances compare equal at all, and `skip` for
 * `@ToString`, whose supercall only adds text (KT-88653).
 */
fun parseCallSuperMode(config: LombokConfig, configKey: String, default: CallSuperMode): CallSuperMode {
    return CallSuperMode.entries.find { it.name.equals(config.getString(configKey), ignoreCase = true) } ?: default
}

class GlobalConfig(
    val accessorsFluent: Boolean,
    val accessorsChain: Boolean?,
    val accessorsPrefix: List<String>,
    val getterNoIsPrefix: Boolean,
    val builderClassName: String,
    val builderFlagUsage: FlagUsageValue?,
    val superBuilderFlagUsage: FlagUsageValue?,
    val singularAuto: Boolean,
    val singularUseGuava: Boolean,
    val logFieldName: String,
    val logFieldIsStatic: Boolean,
    val logFlagUsage: FlagUsageValue?,
    val javaUtilLogFlagUsage: FlagUsageValue?,
    val slf4jLogFlagUsage: FlagUsageValue?,
    val log4jLogFlagUsage: FlagUsageValue?,
    val commonsLogFlagUsage: FlagUsageValue?,
    val floggerLogFlagUsage: FlagUsageValue?,
    val jbossLogFlagUsage: FlagUsageValue?,
    val log4j2LogFlagUsage: FlagUsageValue?,
    val xslf4jLogFlagUsage: FlagUsageValue?,
    val toStringIncludeFieldNames: Boolean,
    val toStringCallSuper: CallSuperMode,
    val toStringOnlyExplicitlyIncluded: Boolean,
    val toStringFlagUsage: FlagUsageValue?,
    val toStringDoNotUseGetters: Boolean,
    val equalsAndHashCodeCallSuper: CallSuperMode,
    val equalsAndHashCodeOnlyExplicitlyIncluded: Boolean,
    val equalsAndHashCodeFlagUsage: FlagUsageValue?,
    val equalsAndHashCodeDoNotUseGetters: Boolean,
    val anyConstructorFlagUsage: FlagUsageValue?,
    val noArgsConstructorFlagUsage: FlagUsageValue?,
    val allArgsConstructorFlagUsage: FlagUsageValue?,
    val requiredArgsConstructorFlagUsage: FlagUsageValue?,
    val fieldDefaultPrivate: Boolean,
    val fieldDefaultFinal: Boolean,
    val utilityClassFlagUsage: FlagUsageValue?,
) {
    companion object {
        fun extract(config: LombokConfig): GlobalConfig {
            return GlobalConfig(
                accessorsFluent = config.getBoolean(ACCESSORS_FLUENT_CONFIG) ?: false,
                accessorsChain = config.getBoolean(ACCESSORS_CHAIN_CONFIG),
                accessorsPrefix = config.getMultiString(ACCESSORS_PREFIX_CONFIG) ?: emptyList(),
                getterNoIsPrefix = config.getBoolean(GETTER_NO_IS_PREFIX_CONFIG) ?: false,
                builderClassName = config.getString(BUILDER_CLASS_NAME_CONFIG) ?: "*Builder",
                builderFlagUsage = parseFlagUsage(config, BUILDER_FLAG_USAGE_CONFIG),
                superBuilderFlagUsage = parseFlagUsage(config, SUPER_BUILDER_FLAG_USAGE_CONFIG),
                singularAuto = config.getBoolean(SINGULAR_AUTO_CONFIG) ?: true,
                singularUseGuava = config.getBoolean(SINGULAR_USE_GUAVA_CONFIG) ?: false,
                logFieldName = config.getString(LOG_FIELD_NAME_CONFIG) ?: "log",
                logFieldIsStatic = config.getBoolean(LOG_FIELD_IS_STATIC_CONFIG) ?: true,
                logFlagUsage = parseFlagUsage(config, LOG_FLAG_USAGE_CONFIG),
                javaUtilLogFlagUsage = parseFlagUsage(config, JAVA_UTIL_LOG_FLAG_USAGE_CONFIG),
                slf4jLogFlagUsage = parseFlagUsage(config, SLF4J_LOG_FLAG_USAGE_CONFIG),
                log4jLogFlagUsage = parseFlagUsage(config, LOG4J_LOG_FLAG_USAGE_CONFIG),
                commonsLogFlagUsage = parseFlagUsage(config, COMMONS_LOG_FLAG_USAGE_CONFIG),
                floggerLogFlagUsage = parseFlagUsage(config, FLOGGER_LOG_FLAG_USAGE_CONFIG),
                jbossLogFlagUsage = parseFlagUsage(config, JBOSS_LOG_FLAG_USAGE_CONFIG),
                log4j2LogFlagUsage = parseFlagUsage(config, LOG4J2_LOG_FLAG_USAGE_CONFIG),
                xslf4jLogFlagUsage = parseFlagUsage(config, XSLF4J_LOG_FLAG_USAGE_CONFIG),
                toStringIncludeFieldNames = config.getBoolean(TO_STRING_INCLUDE_FIELD_NAMES_CONFIG) ?: true,
                toStringCallSuper = parseCallSuperMode(config, TO_STRING_CALL_SUPER_CONFIG, CallSuperMode.Skip),
                toStringOnlyExplicitlyIncluded = config.getBoolean(TO_STRING_ONLY_EXPLICITLY_INCLUDED_CONFIG) ?: false,
                toStringFlagUsage = parseFlagUsage(config, TO_STRING_FLAG_USAGE_CONFIG),
                toStringDoNotUseGetters = config.getBoolean(TO_STRING_DO_NOT_USE_GETTERS_CONFIG) ?: false,
                equalsAndHashCodeCallSuper = parseCallSuperMode(
                    config,
                    EQUALS_AND_HASH_CODE_CALL_SUPER_CONFIG,
                    CallSuperMode.Warn,
                ),
                equalsAndHashCodeOnlyExplicitlyIncluded = config.getBoolean(EQUALS_AND_HASH_CODE_ONLY_EXPLICITLY_INCLUDED_CONFIG) ?: false,
                equalsAndHashCodeFlagUsage = parseFlagUsage(
                    config,
                    EQUALS_AND_HASH_CODE_FLAG_USAGE_CONFIG
                ),
                equalsAndHashCodeDoNotUseGetters = config.getBoolean(EQUALS_AND_HASH_CODE_DO_NOT_USE_GETTERS_CONFIG) ?: false,
                anyConstructorFlagUsage = parseFlagUsage(config, ANY_CONSTRUCTOR_FLAG_USAGE_CONFIG),
                noArgsConstructorFlagUsage = parseFlagUsage(config, NO_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG),
                allArgsConstructorFlagUsage = parseFlagUsage(config, ALL_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG),
                requiredArgsConstructorFlagUsage = parseFlagUsage(config, REQUIRED_ARGS_CONSTRUCTOR_FLAG_USAGE_CONFIG),
                fieldDefaultPrivate = config.getBoolean(FIELD_DEFAULTS_PRIVATE) ?: false,
                fieldDefaultFinal = config.getBoolean(FIELD_DEFAULTS_FINAL) ?: false,
                utilityClassFlagUsage = parseFlagUsage(config, UTILITY_CLASS_FLAG_USAGE_CONFIG),
            )
        }
    }
}

object ConeLombokAnnotations {
    sealed class ConeLombokAnnotation(val annotation: FirAnnotation)

    class Accessors(
        val fluent: Boolean? = null,
        val chain: Boolean? = null,
        val prefix: List<String>? = null,
        annotation: FirAnnotation,
    ) : ConeLombokAnnotation(annotation) {
        companion object : ConeAnnotationCompanion<Accessors>(LombokNames.ACCESSORS_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Accessors {
                val fluent = annotation.getBooleanArgument(FLUENT)
                val chain = annotation.getBooleanArgument(CHAIN)
                val prefix = annotation.getStringArrayArgument(PREFIX)

                return Accessors(fluent, chain, prefix, annotation)
            }
        }
    }

    sealed class AbstractAccessor(val accessLevel: AccessLevel, annotation: FirAnnotation) : ConeLombokAnnotation(annotation)

    class Getter(accessLevel: AccessLevel, annotation: FirAnnotation) : AbstractAccessor(accessLevel, annotation) {
        companion object : ConeAnnotationCompanion<Getter>(LombokNames.GETTER_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Getter = Getter(
                accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(VALUE),
                annotation = annotation,
            )
        }
    }

    class Setter(accessLevel: AccessLevel, annotation: FirAnnotation) : AbstractAccessor(accessLevel, annotation) {
        companion object : ConeAnnotationCompanion<Setter>(LombokNames.SETTER_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Setter = Setter(
                accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(VALUE),
                annotation = annotation,
            )
        }
    }

    class With(val accessLevel: AccessLevel, annotation: FirAnnotation) : ConeLombokAnnotation(annotation) {
        companion object : ConeAnnotationCompanion<With>(LombokNames.WITH_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): With = With(
                accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(VALUE),
                annotation = annotation,
            )
        }
    }

    interface ConstructorAnnotation {
        val accessLevel: AccessLevel
        val staticName: String?

        fun getVariablesForParameters(classSymbol: FirClassSymbol<*>): List<FirVariable>

        fun matchesGivenFunction(session: FirSession, classSymbol: FirClassSymbol<*>, functionSymbol: FirFunctionSymbol<*>): Boolean {
            if (functionSymbol is FirNamedFunctionSymbol && functionSymbol.name.asString() != staticName) return false
            return matchesFunctionParameters(session, classSymbol, functionSymbol)
        }

        fun hidesExplicitConstructor(session: FirSession, classSymbol: FirClassSymbol<*>, constructor: FirConstructor): Boolean {
            if (staticName == null) return false
            return matchesFunctionParameters(session, classSymbol, constructor.symbol)
        }

        @OptIn(SymbolInternals::class)
        private fun matchesFunctionParameters(
            session: FirSession, classSymbol: FirClassSymbol<*>, functionSymbol: FirFunctionSymbol<*>
        ): Boolean {
            val variables = getVariablesForParameters(classSymbol)
            if (variables.size != functionSymbol.valueParameterSymbols.size) return false
            return variables.zip(functionSymbol.valueParameterSymbols).all { [first, second] ->
                first.returnTypeRef.equalWhenResolved(
                    session, if (second.hasJavaOrigin) second.fir.returnTypeRef else second.resolvedReturnTypeRef
                )
            }
        }

        fun generatesPlainNoArgsConstructor(classSymbol: FirClassSymbol<*>): Boolean {
            return staticName == null && getVariablesForParameters(classSymbol).isEmpty()
        }
    }

    class NoArgsConstructor(
        override val accessLevel: AccessLevel,
        override val staticName: String?,
        val force: Boolean,
        annotation: FirAnnotation,
    ) : ConstructorAnnotation, ConeLombokAnnotation(annotation) {
        override fun getVariablesForParameters(classSymbol: FirClassSymbol<*>): List<FirVariable> = emptyList()

        companion object : ConeAnnotationCompanion<NoArgsConstructor>(LombokNames.NO_ARGS_CONSTRUCTOR_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): NoArgsConstructor {
                return NoArgsConstructor(
                    accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(ACCESS),
                    staticName = annotation.getNonBlankStringArgument(STATIC_NAME),
                    force = annotation.getBooleanArgument(FORCE) ?: false,
                    annotation = annotation,
                )
            }
        }
    }

    class AllArgsConstructor(
        override val accessLevel: AccessLevel,
        override val staticName: String? = null,
        annotation: FirAnnotation,
    ) : ConstructorAnnotation, ConeLombokAnnotation(annotation) {
        override fun getVariablesForParameters(classSymbol: FirClassSymbol<*>): List<FirVariable> {
            val actualClassId = annotation.unexpandedClassId

            return buildList {
                for (declaration in @OptIn(DirectDeclarationsAccess::class, SymbolInternals::class) classSymbol.fir.declarations) {
                    if (declaration !is FirJavaField || declaration.isStatic) continue

                    when (actualClassId) {
                        // @Value doesn't use only fields with initializers...
                        Value.classId -> if (declaration.hasInitializer) continue
                        // ... but @Builder and @AllArgsConstructor don't use only FINAL fields with initializers (KT-54054)
                        Builder.classId, classId -> if (declaration.hasInitializer && !declaration.isVar) continue
                    }

                    add(declaration)
                }
            }
        }

        companion object : ConeAnnotationCompanion<AllArgsConstructor>(LombokNames.ALL_ARGS_CONSTRUCTOR_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): AllArgsConstructor {
                return AllArgsConstructor(
                    accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(ACCESS),
                    staticName = annotation.getNonBlankStringArgument(STATIC_NAME),
                    annotation = annotation,
                )
            }
        }
    }

    class RequiredArgsConstructor(
        override val accessLevel: AccessLevel,
        override val staticName: String? = null,
        annotation: FirAnnotation,
    ) : ConstructorAnnotation, ConeLombokAnnotation(annotation) {
        override fun getVariablesForParameters(classSymbol: FirClassSymbol<*>): List<FirVariable> {
            if (!classSymbol.hasJavaOrigin) return classSymbol.primaryConstructorParameters().orEmpty()

            @OptIn(DirectDeclarationsAccess::class, SymbolInternals::class)
            return classSymbol.fir.declarations
                .filterIsInstance<FirJavaField>()
                .filter { it.isFieldRequired() }
        }

        private fun FirJavaField.isFieldRequired(): Boolean {
            if (isStatic) return false
            if (hasInitializer) return false
            if (isVal) return true
            return annotations.any { it.unexpandedClassId?.asSingleFqName() in LombokNames.NON_NULL_ANNOTATIONS }
        }

        companion object : ConeAnnotationCompanion<RequiredArgsConstructor>(LombokNames.REQUIRED_ARGS_CONSTRUCTOR_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): RequiredArgsConstructor {
                return RequiredArgsConstructor(
                    accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(ACCESS),
                    staticName = annotation.getNonBlankStringArgument(STATIC_NAME),
                    annotation = annotation,
                )
            }
        }
    }

    class Data(val staticConstructor: String?, annotation: FirAnnotation) : ConeLombokAnnotation(annotation) {
        fun asSetter(): Setter = Setter(accessLevel = AccessLevel.PUBLIC, annotation = annotation)
        fun asGetter(): Getter = Getter(accessLevel = AccessLevel.PUBLIC, annotation = annotation)

        fun asRequiredArgsConstructor(classSymbol: FirClassSymbol<*>): RequiredArgsConstructor? {
            if (classSymbol.hasJavaOrigin) {
                // Only for Java case with existing explicit constructor and without given static name,
                // @Data does nothing with constructors
                if (containsExplicitConstructor(classSymbol) && staticConstructor == null) return null
            } else {
                if (classSymbol.primaryConstructorParameters()?.all { !it.isVararg } != true) return null
            }
            return RequiredArgsConstructor(
                accessLevel = AccessLevel.PUBLIC,
                staticName = staticConstructor,
                annotation = annotation,
            )
        }

        fun toEqualsAndHashCode(): EqualsAndHashCode {
            return EqualsAndHashCode(null, null, annotation)
        }

        fun toToString(): ToString {
            return ToString(null, null, null, annotation)
        }

        companion object : ConeAnnotationCompanion<Data>(LombokNames.DATA_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Data =
                Data(
                    staticConstructor = annotation.getNonBlankStringArgument(STATIC_CONSTRUCTOR),
                    annotation = annotation,
                )
        }
    }

    class FieldDefaults(
        val level: AccessLevel,
        val makeFinal: Boolean,
        annotation: FirAnnotation,
    ) : ConeLombokAnnotation(annotation) {
        companion object : ConeAnnotationCompanion<FieldDefaults>(LombokNames.FIELD_DEFAULTS_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): FieldDefaults = FieldDefaults(
                level = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(LEVEL, defaultAccessLevel = AccessLevel.NONE),
                makeFinal = annotation.getBooleanArgument(MAKE_FINAL) ?: false,
                annotation = annotation,
            )
        }
    }

    class UtilityClass(annotation: FirAnnotation) : ConeLombokAnnotation(annotation) {
        companion object : ConeAnnotationCompanion<UtilityClass>(LombokNames.UTILITY_CLASS_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): UtilityClass =
                UtilityClass(annotation)
        }
    }

    class Value(val staticConstructor: String?, annotation: FirAnnotation) : ConeLombokAnnotation(annotation) {
        fun asGetter(): Getter = Getter(accessLevel = AccessLevel.PUBLIC, annotation = annotation)

        fun asAllArgsConstructor(classSymbol: FirClassSymbol<*>): AllArgsConstructor? {
            if (classSymbol.hasJavaOrigin) {
                // Only for Java case with existing explicit constructor and without given static name,
                // @Value does nothing with constructors
                if (containsExplicitConstructor(classSymbol) && staticConstructor == null) return null
            } else {
                // We don't support @Value in Kotlin
                return null
            }
            return AllArgsConstructor(accessLevel = AccessLevel.PUBLIC, staticName = staticConstructor, annotation = annotation)
        }

        companion object : ConeAnnotationCompanion<Value>(LombokNames.VALUE_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Value = Value(
                staticConstructor = annotation.getNonBlankStringArgument(STATIC_CONSTRUCTOR),
                annotation = annotation,
            )
        }
    }

    sealed class AbstractBuilder(
        val builderClassName: String?,
        val buildMethodName: String,
        /**
         * The name of the `builder()` factory to generate, or `null` where the annotation suppresses it.
         */
        val builderMethodName: String?,
        val requiresToBuilder: Boolean,
        val accessLevel: AccessLevel,
        val setterPrefix: String?,
        val hasSpecifiedBuilderClassName: Boolean,
        annotation: FirAnnotation,
    ) : ConeLombokAnnotation(annotation) {
        abstract class BuilderConeAnnotationCompanion<T : AbstractBuilder>(
            annotationName: ClassId,
            alternativeAnnotationNames: List<ClassId> = emptyList(),
        ) : ConeAnnotationCompanion<T>(annotationName, alternativeAnnotationNames) {
            protected fun getBuildMethodName(annotation: FirAnnotation): String =
                annotation.getStringArgument(BUILD_METHOD_NAME) ?: "build"

            /**
             * The name of the `builder()` factory to generate, or `null` where the annotation suppresses it.
             *
             * Lombok documents the argument as "if the empty string, suppress generating the `builder`
             * method", and `HandleBuilder` clears its `generateBuilderMethod` flag on exactly `isEmpty()`.
             */
            protected fun getBuilderMethodName(annotation: FirAnnotation): String? {
                val builderMethodName = annotation.getStringArgument(BUILDER_METHOD_NAME) ?: return "builder"
                return builderMethodName.takeIf { it.isNotEmpty() }
            }

            protected fun getRequiresToBuilder(annotation: FirAnnotation): Boolean =
                annotation.getBooleanArgument(TO_BUILDER) ?: false

            protected fun getSetterPrefix(annotation: FirAnnotation): String? =
                annotation.getStringArgument(SETTER_PREFIX)
        }

        /**
         * The visibility of the functions generated *inside* the builder class - its setters and `build()` -
         * which is not always the [accessLevel] the annotation asks for.
         *
         * Mirrors Lombok behavior (https://projectlombok.org/features/Builder#small-print):
         *
         * > If setting the access level to `PROTECTED`, all methods generated inside the builder class are actually generated as `public`;
         * the meaning of the `protected` keyword is different inside the inner class, and the precise behavior that `PROTECTED` would indicate
         * (access by any source in the same package is allowed, as well as any subclasses *from the outer class, marked with `@Builder`* is not possible,
         * and marking the inner members `public` is as close as we can get.
         *
         * A Kotlin builder needs the same of `PRIVATE`, for a reason Lombok never had to state: Java lets a class
         * reach a private member of its own nested class, which is what makes `@Builder(access = PRIVATE)` usable
         * there, while Kotlin's `private` inside the builder class means that class and nothing else - leaving the
         * annotated class unable to call the setters or `build()` of the very builder it asked for (KT-89027).
         * Nothing is widened in practice: the builder class itself stays private, and its members can only be
         * named where its type can. A Java class keeps Lombok's own output.
         */
        fun builderFunctionsVisibility(builderSymbol: FirBasedSymbol<*>): Visibility? {
            val effectiveAccessLevel = when (accessLevel) {
                AccessLevel.PROTECTED -> AccessLevel.PUBLIC
                AccessLevel.PRIVATE -> if (builderSymbol.hasJavaOrigin) accessLevel else AccessLevel.PUBLIC
                else -> accessLevel
            }

            return effectiveAccessLevel.toVisibility(builderSymbol)
        }
    }

    class Builder(
        builderClassName: String?,
        buildMethodName: String,
        builderMethodName: String?,
        requiresToBuilder: Boolean,
        accessLevel: AccessLevel,
        setterPrefix: String?,
        hasSpecifiedBuilderClassName: Boolean,
        annotation: FirAnnotation,
    ) : AbstractBuilder(
        builderClassName,
        buildMethodName,
        builderMethodName,
        requiresToBuilder,
        accessLevel,
        setterPrefix,
        hasSpecifiedBuilderClassName,
        annotation,
    ) {
        fun asAllArgsConstructor(classSymbol: FirClassSymbol<*>): AllArgsConstructor? =
            runIf(!containsExplicitConstructor(classSymbol)) {
                AllArgsConstructor(accessLevel = AccessLevel.PACKAGE, annotation = annotation)
            }

        companion object : BuilderConeAnnotationCompanion<Builder>(LombokNames.BUILDER_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Builder {
                val specifiedBuilderClassName = annotation.getStringArgument(BUILDER_CLASS_NAME)
                return Builder(
                    builderClassName = specifiedBuilderClassName,
                    buildMethodName = getBuildMethodName(annotation),
                    builderMethodName = getBuilderMethodName(annotation),
                    requiresToBuilder = getRequiresToBuilder(annotation),
                    accessLevel = @OptIn(DirectDeclarationsAccess::class) annotation.getAccessLevel(ACCESS),
                    setterPrefix = getSetterPrefix(annotation),
                    hasSpecifiedBuilderClassName = specifiedBuilderClassName != null,
                    annotation = annotation,
                )
            }
        }
    }

    class SuperBuilder(
        builderClassName: String?,
        buildMethodName: String,
        builderMethodName: String?,
        requiresToBuilder: Boolean,
        setterPrefix: String?,
        hasSpecifiedBuilderClassName: Boolean,
        annotation: FirAnnotation,
    ) : AbstractBuilder(
        builderClassName,
        buildMethodName,
        builderMethodName,
        requiresToBuilder,
        AccessLevel.PUBLIC,
        setterPrefix,
        hasSpecifiedBuilderClassName,
        annotation,
    ) {
        companion object : BuilderConeAnnotationCompanion<SuperBuilder>(
            LombokNames.SUPER_BUILDER_ID,
            listOf(LombokNames.EXPERIMENTAL_SUPER_BUILDER_ID),
        ) {
            override fun extract(annotation: FirAnnotation, session: FirSession): SuperBuilder {
                return SuperBuilder(
                    builderClassName = null,
                    buildMethodName = getBuildMethodName(annotation),
                    builderMethodName = getBuilderMethodName(annotation),
                    requiresToBuilder = getRequiresToBuilder(annotation),
                    setterPrefix = getSetterPrefix(annotation),
                    hasSpecifiedBuilderClassName = false, // SuperBuilder annotation doesn't have an arg for specifying builder class name
                    annotation = annotation,
                )
            }
        }
    }

    class Singular(
        val singularName: String?,
        val allowNull: Boolean,
        annotation: FirAnnotation,
    ) : ConeLombokAnnotation(annotation) {
        companion object : ConeAnnotationCompanion<Singular>(LombokNames.SINGULAR_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): Singular {
                return Singular(
                    singularName = annotation.getStringArgument(VALUE),
                    allowNull = annotation.getBooleanArgument(IGNORE_NULL_COLLECTIONS) ?: false,
                    annotation = annotation,
                )
            }
        }
    }

    sealed class AbstractLog(
        annotation: FirAnnotation,
        val loggerClassId: ClassId,
        val factoryClassId: ClassId = loggerClassId,
        val getMethodName: Name = DEFAULT_GET_METHOD_NAME,
        initializeTopic: Boolean = true,
    ) : ConeLombokAnnotation(annotation) {
        companion object {
            val DEFAULT_GET_METHOD_NAME = Name.identifier("getLogger")
        }

        @OptIn(DirectDeclarationsAccess::class)
        val accessLevel: AccessLevel = annotation.getAccessLevel(ACCESS, defaultAccessLevel = AccessLevel.PRIVATE)
        val topic: String = runIf(initializeTopic) { annotation.getStringArgument(TOPIC) } ?: ""
    }

    class Log(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = LOG_LOGGER_CLASS_ID,
    ) {
        companion object : ConeAnnotationCompanion<Log>(LombokNames.LOG_ID) {
            val LOG_LOGGER_CLASS_ID = ClassId.fromString("java.util.logging/Logger")

            override fun extract(annotation: FirAnnotation, session: FirSession): Log = Log(annotation)
        }
    }

    class Slf4jLog(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = SLF4J_LOGGER_CLASS_ID,
        factoryClassId = SLF4J_FACTORY_CLASS_ID,
    ) {
        companion object : ConeAnnotationCompanion<Slf4jLog>(LombokNames.SLF4J_ID) {
            private val SLF4J_FQ_NAME = FqName("org.slf4j")
            val SLF4J_LOGGER_CLASS_ID = ClassId(SLF4J_FQ_NAME, Name.identifier("Logger"))
            val SLF4J_FACTORY_CLASS_ID = ClassId(SLF4J_FQ_NAME, Name.identifier("LoggerFactory"))

            override fun extract(annotation: FirAnnotation, session: FirSession): Slf4jLog = Slf4jLog(annotation)
        }
    }

    class Log4jLog(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = LOG4J_LOGGER_CLASS_ID,
    ) {
        companion object : ConeAnnotationCompanion<Log4jLog>(LombokNames.LOG4J_ID) {
            val LOG4J_LOGGER_CLASS_ID = ClassId.fromString("org.apache.log4j/Logger")

            override fun extract(annotation: FirAnnotation, session: FirSession): Log4jLog = Log4jLog(annotation)
        }
    }

    class CommonsLog(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = COMMONS_LOGGER_CLASS_ID,
        factoryClassId = COMMONS_FACTORY_CLASS_ID,
        getMethodName = COMMONS_GET_METHOD_NAME,
    ) {
        companion object : ConeAnnotationCompanion<CommonsLog>(LombokNames.COMMONS_LOG_ID) {
            private val COMMONS_LOG_FQ_NAME = FqName("org.apache.commons.logging")
            val COMMONS_LOGGER_CLASS_ID = ClassId(COMMONS_LOG_FQ_NAME, Name.identifier("Log"))
            val COMMONS_FACTORY_CLASS_ID = ClassId(COMMONS_LOG_FQ_NAME, Name.identifier("LogFactory"))
            val COMMONS_GET_METHOD_NAME = Name.identifier("getLog")

            override fun extract(annotation: FirAnnotation, session: FirSession): CommonsLog = CommonsLog(annotation)
        }
    }

    class FloggerLog(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = FLOGGER_LOGGER_CLASS_ID,
        getMethodName = FLOGGER_GET_METHOD_NAME,
        initializeTopic = false,
    ) {
        companion object : ConeAnnotationCompanion<FloggerLog>(LombokNames.FLOGGER_ID) {
            val FLOGGER_LOGGER_CLASS_ID = ClassId.fromString("com.google.common.flogger/FluentLogger")
            val FLOGGER_GET_METHOD_NAME = Name.identifier("forEnclosingClass")

            override fun extract(annotation: FirAnnotation, session: FirSession): FloggerLog = FloggerLog(annotation)
        }
    }

    class JBossLog(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = JBOSS_LOGGER_CLASS_ID,
    ) {
        companion object : ConeAnnotationCompanion<JBossLog>(LombokNames.JBOSS_LOG_ID) {
            val JBOSS_LOGGER_CLASS_ID = ClassId.fromString("org.jboss.logging/Logger")

            override fun extract(annotation: FirAnnotation, session: FirSession): JBossLog = JBossLog(annotation)
        }
    }

    class Log4j2Log(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = LOG4J2_LOGGER_CLASS_ID,
        factoryClassId = LOG4J2_FACTORY_CLASS_ID,
    ) {
        companion object : ConeAnnotationCompanion<Log4j2Log>(LombokNames.LOG4J2_ID) {
            private val LOG4J2_FQ_NAME = FqName("org.apache.logging.log4j")
            val LOG4J2_LOGGER_CLASS_ID = ClassId(LOG4J2_FQ_NAME, Name.identifier("Logger"))
            val LOG4J2_FACTORY_CLASS_ID = ClassId(LOG4J2_FQ_NAME, Name.identifier("LogManager"))

            override fun extract(annotation: FirAnnotation, session: FirSession): Log4j2Log = Log4j2Log(annotation)
        }
    }

    class XSlf4jLog(annotation: FirAnnotation) : AbstractLog(
        annotation,
        loggerClassId = XSLF4J_LOGGER_CLASS_ID,
        factoryClassId = XSLF4J_FACTORY_CLASS_ID,
        getMethodName = XSLF4J_GET_METHOD_NAME,
    ) {
        companion object : ConeAnnotationCompanion<XSlf4jLog>(LombokNames.XSLF4J_ID) {
            private val XSLF4J_FQ_NAME = FqName("org.slf4j.ext")
            val XSLF4J_LOGGER_CLASS_ID = ClassId(XSLF4J_FQ_NAME, Name.identifier("XLogger"))
            val XSLF4J_FACTORY_CLASS_ID = ClassId(XSLF4J_FQ_NAME, Name.identifier("XLoggerFactory"))
            val XSLF4J_GET_METHOD_NAME = Name.identifier("getXLogger")

            override fun extract(annotation: FirAnnotation, session: FirSession): XSlf4jLog = XSlf4jLog(annotation)
        }
    }

    interface CallSuper {
        val callSuper: CallSuperMode?
    }

    /**
     * Drop `doNotUseGetters`, `exclude`, `of` arguments but report diagnostics on them.
     *   * `doNotUseGetters` isn't relevant in Kotlin;
     *   * `exclude`, `of` will soon be marked as deprecated in Lombok, so don't support them beforehand.
     */
    class ToString(
        val includeFieldNames: Boolean?,
        override val callSuper: CallSuperMode?,
        val onlyExplicitlyIncluded: Boolean?,
        annotation: FirAnnotation,
    ) : ConeLombokAnnotation(annotation), CallSuper {
        companion object : ConeAnnotationCompanion<ToString>(LombokNames.TO_STRING_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): ToString {
                return ToString(
                    includeFieldNames = annotation.getBooleanArgument(INCLUDE_FIELD_NAMES),
                    callSuper = annotation.getBooleanArgument(CALL_SUPER)?.let { if (it) CallSuperMode.Call else CallSuperMode.Skip },
                    onlyExplicitlyIncluded = annotation.getBooleanArgument(ONLY_EXPLICITLY_INCLUDED),
                    annotation = annotation,
                )
            }
        }
    }

    /**
     * Drop `doNotUseGetters`, `exclude`, `of` arguments but report diagnostics on them.
     *   * `doNotUseGetters` isn't relevant in Kotlin;
     *   * `exclude`, `of` will soon be marked as deprecated in Lombok, so don't support them beforehand.
     */
    class EqualsAndHashCode(
        override val callSuper: CallSuperMode?,
        val onlyExplicitlyIncluded: Boolean?,
        annotation: FirAnnotation,
    ) : ConeLombokAnnotation(annotation), CallSuper {
        companion object : ConeAnnotationCompanion<EqualsAndHashCode>(LombokNames.EQUALS_AND_HASH_CODE_ID) {
            override fun extract(annotation: FirAnnotation, session: FirSession): EqualsAndHashCode {
                return EqualsAndHashCode(
                    callSuper = annotation.getBooleanArgument(CALL_SUPER)?.let { if (it) CallSuperMode.Call else CallSuperMode.Skip },
                    onlyExplicitlyIncluded = annotation.getBooleanArgument(ONLY_EXPLICITLY_INCLUDED),
                    annotation = annotation,
                )
            }
        }
    }
}
