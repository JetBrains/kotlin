/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok

import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers.TO_STRING
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds
import org.jetbrains.kotlin.diagnostics.error0
import org.jetbrains.kotlin.diagnostics.error1
import org.jetbrains.kotlin.diagnostics.error2
import org.jetbrains.kotlin.diagnostics.errorWithoutSource
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.BaseSourcelessDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers
import org.jetbrains.kotlin.diagnostics.rendering.Renderer
import org.jetbrains.kotlin.diagnostics.strongWarning0
import org.jetbrains.kotlin.diagnostics.strongWarning1
import org.jetbrains.kotlin.diagnostics.strongWarning2
import org.jetbrains.kotlin.diagnostics.warning0
import org.jetbrains.kotlin.diagnostics.warning1
import org.jetbrains.kotlin.diagnostics.warning2
import org.jetbrains.kotlin.diagnostics.warningWithoutSource
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirDiagnosticRenderers
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirDiagnosticRenderers.KOTLIN_TARGETS
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirDiagnosticRenderers.RENDER_TYPE
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirDiagnosticRenderers.SYMBOLS_ON_NEXT_LINES
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.lombok.LombokCliDiagnostics.LOMBOK_CONFIG_IS_MISSING
import org.jetbrains.kotlin.lombok.LombokCliDiagnostics.LOMBOK_PLUGIN_IS_EXPERIMENTAL
import org.jetbrains.kotlin.lombok.LombokCliDiagnostics.UNKNOWN_PLUGIN_OPTION
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.ANNOTATION_ARGUMENT_IS_NOT_SUPPORTED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UNSUPPORTED_ACCESS_LEVEL
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.ANNOTATION_HAS_NO_EFFECT
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.ANNOTATION_IS_NOT_SUPPORTED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.CAN_EQUAL_FUNCTION_IS_NOT_OVERRIDABLE_IN_SUPERCLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.DO_NOT_USE_GETTERS_IRRELEVANT
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.EQUALS_OR_HASH_CODE_FUNCTIONS_ALREADY_EXIST
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.EQUALS_OR_HASH_CODE_FUNCTIONS_ARE_FINAL_IN_SUPERCLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.EXCLUDE_AND_INCLUDE_MUTUALLY_EXCLUSIVE
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.EXCLUDE_IS_REDUNDANT_FOR_DOLLAR_PREFIXED_PROPERTY
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.EXCLUDE_IS_REDUNDANT_FOR_ONLY_EXPLICITLY_INCLUDED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.FLAG_USAGE_ERROR
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.FLAG_USAGE_WARNING
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.LOG_PROPERTY_ALREADY_EXISTS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.NO_ARGS_CONSTRUCTOR_ALREADY_EXISTS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.STATIC_CONSTRUCTOR_ALREADY_EXISTS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.CALL_SUPER_NOT_CALLED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.CALL_SUPER_TO_ANY_IS_POINTLESS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.COMPANION_OBJECT_IS_NOT_GENERATED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.TO_STRING_FUNCTION_ALREADY_EXISTS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.TO_STRING_FUNCTION_IS_FINAL_IN_SUPERCLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.NO_ARGS_CONSTRUCTOR_FORCE_REQUIRED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.NO_NOARG_CONSTRUCTOR_IN_SUPERCLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_WILL_IGNORE_INITIALIZING_EXPRESSION
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_DEFAULT_REQUIRES_INITIALIZING_EXPRESSION
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_DEFAULT_INITIALIZER_USES_INSTANCE
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_DEFAULT_AND_SINGULAR_MIXED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_PROPERTY_NOT_INCLUDED
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_PROPERTY_NOT_INCLUDED_ERROR
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_REQUIRES_EXPLICIT_RETURN_TYPE
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_REQUIRES_PRIMARY_CONSTRUCTOR
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.BUILDER_WITH_RECEIVER_OR_CONTEXT_PARAMETERS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.TO_BUILDER_CANNOT_OBTAIN
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.SINGULAR_REQUIRES_EXPLICIT_NAME
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.CANNOT_SINGULARIZE_NAME
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.COMPANION_OBJECT_SERIALIZABLE_CONFLICT
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.LOMBOK_GENERATED_DECLARATION_CLASH
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.LOMBOK_RESOLVED_TO_EXCLUDED_BUILDER_SETTER
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.NOT_INCLUDED_REASON
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UNSUPPORTED_SINGULAR_TYPE
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.SINGULAR_REQUIRES_GUAVA
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.SUSPEND_BUILDER_METHOD
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UTILITY_CLASS_CANNOT_BE_MADE_STATIC
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UTILITY_CLASS_CANNOT_HAVE_DECLARED_CONSTRUCTORS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UTILITY_CLASS_ON_INNER_CLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UTILITY_CLASS_ON_LOCAL_CLASS
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.UTILITY_CLASS_ON_OPEN_CLASS
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import kotlin.getValue

object LombokCliDiagnostics : KtDiagnosticsContainer() {
    val LOMBOK_PLUGIN_IS_EXPERIMENTAL by warningWithoutSource()
    val LOMBOK_CONFIG_IS_MISSING by warningWithoutSource()
    val UNKNOWN_PLUGIN_OPTION by errorWithoutSource()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = LombokCliDiagnosticsMessages
}

object LombokFirDiagnostics : KtDiagnosticsContainer() {
    val ANNOTATION_IS_NOT_SUPPORTED by strongWarning1<Name>()
    val ANNOTATION_ARGUMENT_IS_NOT_SUPPORTED by strongWarning1<Name>()
    val LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL by error1<String>()
    val LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER by error1<String>()
    val ANNOTATION_HAS_NO_EFFECT by strongWarning2<String, Collection<KotlinTarget>>()
    val LOG_PROPERTY_ALREADY_EXISTS by strongWarning1<Name>()

    val UNSUPPORTED_ACCESS_LEVEL by error1<Name>()

    /**
     * An error, where [ANNOTATION_HAS_NO_EFFECT] next to it is a strong warning. Lombok reports its own
     * counterparts as errors too - "NoArgsConstructor is only supported on a class or an enum." for a record,
     * "@Builder is not supported on non-static nested classes." for an inner class - and nothing is generated
     * for such a class here either, so the code could never have worked: what an error refuses is a build that
     * was going to fail at run time, or not link at all.
     */
    val ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS by error2<Name, String>()
    val FLAG_USAGE_WARNING by warning1<Name>()
    val FLAG_USAGE_ERROR by error1<Name>()
    val EXCLUDE_AND_INCLUDE_MUTUALLY_EXCLUSIVE by error1<Name>()
    val EXCLUDE_IS_REDUNDANT_FOR_DOLLAR_PREFIXED_PROPERTY by warning1<Name>()
    val EXCLUDE_IS_REDUNDANT_FOR_ONLY_EXPLICITLY_INCLUDED by warning1<Name>()
    val DO_NOT_USE_GETTERS_IRRELEVANT by warning0()
    val CALL_SUPER_NOT_CALLED by warning2<String, Name>()
    val CALL_SUPER_TO_ANY_IS_POINTLESS by error1<String>()

    val TO_STRING_FUNCTION_ALREADY_EXISTS by warning0()
    val TO_STRING_FUNCTION_IS_FINAL_IN_SUPERCLASS by error1<Name>()
    val NO_ARGS_CONSTRUCTOR_FORCE_REQUIRED by error0()
    val NO_ARGS_CONSTRUCTOR_ALREADY_EXISTS by warning0()
    val NO_NOARG_CONSTRUCTOR_IN_SUPERCLASS by error0()
    val STATIC_CONSTRUCTOR_ALREADY_EXISTS by strongWarning2<Name, Name>()
    val EQUALS_OR_HASH_CODE_FUNCTIONS_ALREADY_EXIST by error0()
    val EQUALS_OR_HASH_CODE_FUNCTIONS_ARE_FINAL_IN_SUPERCLASS by error1<Name>()
    val CAN_EQUAL_FUNCTION_IS_NOT_OVERRIDABLE_IN_SUPERCLASS by error1<Name>()

    val COMPANION_OBJECT_IS_NOT_GENERATED by strongWarning0(PositioningStrategyKinds.NAME_IDENTIFIER)
    val COMPANION_OBJECT_SERIALIZABLE_CONFLICT by warning0(PositioningStrategyKinds.NAME_IDENTIFIER)

    val BUILDER_WILL_IGNORE_INITIALIZING_EXPRESSION by warning0()
    val BUILDER_DEFAULT_REQUIRES_INITIALIZING_EXPRESSION by warning0()
    val BUILDER_DEFAULT_INITIALIZER_USES_INSTANCE by error0()
    val BUILDER_DEFAULT_AND_SINGULAR_MIXED by error0()
    val BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY by strongWarning1<String>()
    val BUILDER_PROPERTY_NOT_INCLUDED by strongWarning2<Name, NotIncludedReason>(PositioningStrategyKinds.DECLARATION_NAME)
    val BUILDER_PROPERTY_NOT_INCLUDED_ERROR by strongWarning2<Name, NotIncludedReason>(PositioningStrategyKinds.DECLARATION_NAME)
    val LOMBOK_RESOLVED_TO_EXCLUDED_BUILDER_SETTER by error1<FirPropertySymbol>()
    val BUILDER_REQUIRES_EXPLICIT_RETURN_TYPE by error0()
    val BUILDER_REQUIRES_PRIMARY_CONSTRUCTOR by error1<Name>()
    val BUILDER_WITH_RECEIVER_OR_CONTEXT_PARAMETERS by error0()
    val SUSPEND_BUILDER_METHOD by error0()
    val TO_BUILDER_CANNOT_OBTAIN by error1<Name>()
    val SINGULAR_REQUIRES_EXPLICIT_NAME by error0()
    val CANNOT_SINGULARIZE_NAME by error0()
    val UNSUPPORTED_SINGULAR_TYPE by error1<ConeKotlinType>()
    val SINGULAR_REQUIRES_GUAVA by error1<FqName>()

    val UTILITY_CLASS_ON_LOCAL_CLASS by error0()
    val UTILITY_CLASS_ON_INNER_CLASS by error0()
    val UTILITY_CLASS_ON_OPEN_CLASS by error0()
    val UTILITY_CLASS_CANNOT_BE_MADE_STATIC by error0()
    val UTILITY_CLASS_CANNOT_HAVE_DECLARED_CONSTRUCTORS by error0()
    val UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS by error0()

    val LOMBOK_GENERATED_DECLARATION_CLASH by error1<Collection<FirBasedSymbol<*>>>(PositioningStrategyKinds.NAME_IDENTIFIER)

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = LombokFirDiagnosticsMessages

    enum class NotIncludedReason(internal val message: String?) {
        CLASS_PROPERTY_IN_PRESENCE_OF_PARAMETERS(
            "builder fields are generated from the primary constructor's value parameters. " +
                    "To make the property a builder field, declare it in the primary constructor. " +
                    "You may also move @Builder annotation from the class to its constructor to avoid this warning"
        ),
        VAL_BODY_PROPERTY(
            "builder fields are generated from the mutable properties if there are no primary constructor parameters. " +
                    "To make the property a builder field, declare it in the primary constructor or change it to be a mutable property"
        ),
        HAS_IMPLICIT_RETURN_TYPE(
            "its type must not be implicit. Specify a type explicitly to include property in builder"
        ),
        HAS_NO_BACKING_FIELD(
            "properties without backing fields cannot be initialized in builder and thus are not included into it"
        ),

        /**
         * We still don't include this property into builder, but don't report about it
         */
        NOT_REPORTED(null),
        ;

        override fun toString(): String = message ?: "???"
    }

    internal val NOT_INCLUDED_REASON = Renderer { element: NotIncludedReason ->
        element.message ?: error("This reason should never be used in a real diagnostic")
    }
}

object LombokCliDiagnosticsMessages : BaseSourcelessDiagnosticRendererFactory() {
    override val MAP by KtDiagnosticFactoryToRendererMap("CLI") { map ->
        map.put(LOMBOK_PLUGIN_IS_EXPERIMENTAL, MESSAGE_PLACEHOLDER)
        map.put(LOMBOK_CONFIG_IS_MISSING, MESSAGE_PLACEHOLDER)
        map.put(UNKNOWN_PLUGIN_OPTION, MESSAGE_PLACEHOLDER)
    }
}

object LombokFirDiagnosticsMessages : BaseDiagnosticRendererFactory() {
    const val FLAG_USAGE_MESSAGE = "Use of any @''{0}'' is flagged according to lombok configuration."
    override val MAP by KtDiagnosticFactoryToRendererMap("FIR") { map ->
        map.put(ANNOTATION_IS_NOT_SUPPORTED, "Lombok annotation ''{0}'' is not supported in Kotlin.", CommonRenderers.NAME)
        map.put(
            ANNOTATION_ARGUMENT_IS_NOT_SUPPORTED,
            "Lombok annotation argument ''{0}'' is not supported in Kotlin.",
            CommonRenderers.NAME
        )
        map.put(
            LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL,
            "Lombok annotation argument must be a string literal. Consider replacing it with ''{0}''.",
            CommonRenderers.STRING,
        )
        map.put(
            LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER,
            "Lombok annotation argument ''{0}'' is not a valid Java identifier.",
            CommonRenderers.STRING,
        )
        map.put(
            UNSUPPORTED_ACCESS_LEVEL,
            "''AccessLevel.{0}'' is not supported for Kotlin declarations.",
            CommonRenderers.NAME
        )
        map.put(
            ANNOTATION_HAS_NO_EFFECT,
            "This annotation has no effect on target ''{0}''. Relevant targets: {1}.",
            TO_STRING,
            KOTLIN_TARGETS,
        )
        map.put(
            ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS,
            "''{0}'' is not supported on {1} classes.",
            CommonRenderers.NAME,
            TO_STRING,
        )
        map.put(FLAG_USAGE_WARNING, FLAG_USAGE_MESSAGE, CommonRenderers.NAME)
        map.put(FLAG_USAGE_ERROR, FLAG_USAGE_MESSAGE, CommonRenderers.NAME)

        map.put(LOG_PROPERTY_ALREADY_EXISTS, "Property ''{0}'' already exists.", CommonRenderers.NAME)
        map.put(TO_STRING_FUNCTION_ALREADY_EXISTS, "Not generating 'toString()': A method with that name already exists.")
        map.put(
            TO_STRING_FUNCTION_IS_FINAL_IN_SUPERCLASS,
            "Cannot generate ''toString()'': it is final in ''{0}'' and cannot be overridden.",
            CommonRenderers.NAME,
        )
        map.put(
            CALL_SUPER_NOT_CALLED,
            "Generating ''{0}'' implementation but without a call to superclass, even though this class does not extend ''Any''. " +
                    "If this is intentional, add ''@{1}(callSuper=false)'' to your type.",
            CommonRenderers.STRING,
            CommonRenderers.NAME,
        )
        map.put(
            CALL_SUPER_TO_ANY_IS_POINTLESS,
            "Generating ''{0}'' with a supercall to ''Any'' is pointless: ''Any'' compares by identity.",
            CommonRenderers.STRING,
        )
        map.put(
            EXCLUDE_AND_INCLUDE_MUTUALLY_EXCLUSIVE,
            "''@{0}.Exclude'' and ''@{0}.Include'' are mutually exclusive; the ''@Include'' annotation will be ignored.",
            CommonRenderers.NAME,
        )
        map.put(
            EXCLUDE_IS_REDUNDANT_FOR_DOLLAR_PREFIXED_PROPERTY,
            "''@{0}.Exclude'' is not needed: a property whose name starts with ''$'' is not included anyway.",
            CommonRenderers.NAME,
        )
        map.put(
            EXCLUDE_IS_REDUNDANT_FOR_ONLY_EXPLICITLY_INCLUDED,
            "''@{0}.Exclude'' is not needed: ''onlyExplicitlyIncluded'' is set, so this property is not included anyway.",
            CommonRenderers.NAME,
        )
        map.put(
            DO_NOT_USE_GETTERS_IRRELEVANT,
            "The 'doNotUseGetters' parameter has no effect in Kotlin. " +
                    "Unlike Java, Kotlin properties do not distinguish between direct field access and getter calls."
        )
        map.put(
            NO_ARGS_CONSTRUCTOR_FORCE_REQUIRED,
            "Class contains required properties. " +
                    "Use '@NoArgsConstructor(force = true)' to force-initialize them to default values (0 / false / null)."
        )
        map.put(
            NO_NOARG_CONSTRUCTOR_IN_SUPERCLASS,
            "The superclass has no constructor without arguments for the generated one to delegate to. " +
                    "Nothing is generated.",
        )
        // Lombok itself stays silent about both clashes below and lets `javac` reject the duplicate it generated,
        // so the wording follows `javac`'s "{0} {1} is already defined in {2} {3}" rather than a Lombok original.
        map.put(NO_ARGS_CONSTRUCTOR_ALREADY_EXISTS, "Constructor without parameters is already defined.")
        map.put(
            STATIC_CONSTRUCTOR_ALREADY_EXISTS,
            "Method ''{0}()'' is already defined in ''{1}''.",
            CommonRenderers.NAME,
            CommonRenderers.NAME,
        )
        map.put(
            EQUALS_OR_HASH_CODE_FUNCTIONS_ALREADY_EXIST,
            "Not generating 'equals' and 'hashCode': A method with one of those names already exists. (Either both or none of these methods will be generated)."
        )
        map.put(
            COMPANION_OBJECT_IS_NOT_GENERATED,
            "Companion object required by Lombok can not be generated: existing declaration with the same name already exists.",
        )
        map.put(
            COMPANION_OBJECT_SERIALIZABLE_CONFLICT,
            "Companion object required by Lombok can not be generated: kotlinx-serialization generates it. Explicitly declare a 'companion object'.",
        )
        map.put(
            EQUALS_OR_HASH_CODE_FUNCTIONS_ARE_FINAL_IN_SUPERCLASS,
            "Cannot generate ''equals'' and ''hashCode'': one of them is final in ''{0}'' and cannot be overridden.",
            CommonRenderers.NAME,
        )
        map.put(
            CAN_EQUAL_FUNCTION_IS_NOT_OVERRIDABLE_IN_SUPERCLASS,
            "Cannot generate ''canEqual'': ''canEqual'' in ''{0}'' cannot be overridden, as it is final or its parameter type is not ''Any?''.",
            CommonRenderers.NAME,
        )
        map.put(
            BUILDER_WILL_IGNORE_INITIALIZING_EXPRESSION,
            "'@Builder' will ignore the initializing expression entirely. To use the initializing expression as a default, add '@Builder.Default'."
        )
        map.put(
            BUILDER_DEFAULT_REQUIRES_INITIALIZING_EXPRESSION,
            "'@Builder.Default' requires an initializing expression (' = something;')."
        )
        map.put(
            BUILDER_DEFAULT_INITIALIZER_USES_INSTANCE,
            "The initializer of a '@Builder.Default' property declared in the class body cannot use the instance being built: " +
                    "'build()' evaluates it before the instance is created. " +
                    "To refer to other builder fields, declare the properties in the primary constructor with default values."
        )
        map.put(
            BUILDER_DEFAULT_AND_SINGULAR_MIXED,
            "'@Builder.Default' and '@Singular' cannot be mixed."
        )
        map.put(
            BUILDER_FIELD_ANNOTATION_ON_BODY_PROPERTY,
            "''@{0}'' has no effect on a read-only property declared in the class body: a Kotlin class builds out of the " +
                    "value parameters of the constructor, mutable properties, or function ''build()'' calls, so only those are builder fields. " +
                    "Declare the property in the primary constructor to make it one.",
            CommonRenderers.STRING,
        )
        map.put(
            BUILDER_PROPERTY_NOT_INCLUDED,
            "Property ''{0}'' is not included in the builder: {1}.",
            CommonRenderers.NAME,
            NOT_INCLUDED_REASON,
        )
        map.put(
            BUILDER_PROPERTY_NOT_INCLUDED_ERROR,
            "Property ''{0}'' is not included in the builder: {1}.",
            CommonRenderers.NAME,
            NOT_INCLUDED_REASON,
        )
        map.put(
            LOMBOK_RESOLVED_TO_EXCLUDED_BUILDER_SETTER,
            "This call resolves to the builder setter of property ''{0}'', which is not included in the builder.",
            FirDiagnosticRenderers.SYMBOL,
        )
        map.put(
            BUILDER_REQUIRES_EXPLICIT_RETURN_TYPE,
            "It's prohibited to use '@Builder' on functions without explicitly given return type. " +
                    "Specify the return type explicitly."
        )
        map.put(
            BUILDER_WITH_RECEIVER_OR_CONTEXT_PARAMETERS,
            "'@Builder' is not supported on a declaration with an extension receiver or context parameters."
        )
        map.put(
            SUSPEND_BUILDER_METHOD,
            "'@Builder' is not supported on suspend functions."
        )
        map.put(
            BUILDER_REQUIRES_PRIMARY_CONSTRUCTOR,
            "''{0}'' on a Kotlin class builds out of its primary constructor, and this class has none. " +
                    "Declare a primary constructor, or annotate one of its secondary constructors with ''@Builder'' instead.",
            CommonRenderers.NAME,
        )
        map.put(
            TO_BUILDER_CANNOT_OBTAIN,
            "''toBuilder()'' has no way to obtain a value for ''{0}'': the class declares no property of that name. " +
                    "Declare the parameter as a property, or drop ''toBuilder = true''.",
            CommonRenderers.NAME,
        )
        map.put(
            SINGULAR_REQUIRES_EXPLICIT_NAME,
            "The singular must be specified explicitly (e.g. @Singular(\"task\")) because auto singularization is disabled."
        )
        map.put(
            CANNOT_SINGULARIZE_NAME,
            "Cannot singularize this name; specify the singular explicitly (e.g. @Singular(\"sheep\"))."
        )
        map.put(
            UNSUPPORTED_SINGULAR_TYPE,
            "Lombok does not know how to create the singular-form builder methods for type ''{0}''; these methods will not be generated.",
            RENDER_TYPE,
        )
        map.put(
            SINGULAR_REQUIRES_GUAVA,
            "Package ''{0}'' does not exist. ''lombok.singular.useGuava'' requires Guava on the classpath.",
            TO_STRING,
        )
        map.put(
            UTILITY_CLASS_ON_LOCAL_CLASS,
            "@UtilityClass cannot be placed on a method local or anonymous inner class, or any class nested in such a class."
        )
        map.put(
            UTILITY_CLASS_ON_INNER_CLASS,
            "@UtilityClass cannot be placed on an inner class."
        )
        map.put(
            UTILITY_CLASS_ON_OPEN_CLASS,
            "@UtilityClass cannot be placed on an open class."
        )
        map.put(
            UTILITY_CLASS_CANNOT_BE_MADE_STATIC,
            "@UtilityClass automatically makes the class static, however, this class cannot be made static."
        )
        map.put(
            UTILITY_CLASS_CANNOT_HAVE_DECLARED_CONSTRUCTORS,
            "@UtilityClasses cannot have declared constructors."
        )
        map.put(
            UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS,
            "@UtilityClass is only supported on a class."
        )
        map.put(
            LOMBOK_GENERATED_DECLARATION_CLASH,
            "Some Lombok-generated declarations have conflicting signatures:{0}",
            SYMBOLS_ON_NEXT_LINES
        )
    }
}
