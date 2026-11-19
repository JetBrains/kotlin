/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.checkers.generator.diagnostics

import com.intellij.psi.PsiElement
import com.intellij.psi.impl.source.tree.LeafPsiElement
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.MavenComparableVersion
import org.jetbrains.kotlin.contracts.description.EventOccurrencesRange
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.EffectiveVisibility
import org.jetbrains.kotlin.descriptors.RelationToType
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.diagnostics.WhenMissingCase
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.checkers.generator.diagnostics.model.*
import org.jetbrains.kotlin.fir.declarations.FirDeprecationInfo
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeReceiverInfo
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.resolve.ForbiddenNamedArgumentsTarget
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import org.jetbrains.kotlin.resolve.multiplatform.ExpectActualAnnotationsIncompatibilityType
import org.jetbrains.kotlin.resolve.multiplatform.ExpectActualMatchingCompatibility
import org.jetbrains.kotlin.serialization.deserialization.IncompatibleVersionErrorData
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.util.PrivateForInline
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadOnlyProperty

@Suppress("UNUSED_VARIABLE", "LocalVariableName", "ClassName", "unused")
@OptIn(PrivateForInline::class)
object DIAGNOSTICS_LIST : DiagnosticList("FirErrors") {
    val MetaErrors by object : DiagnosticGroup("Meta-errors") {
        val UNSUPPORTED by error<PsiElement> {
            parameter<String>("unsupported")
        }
        val UNSUPPORTED_FEATURE by error<PsiElement> {
            parameter<Pair<LanguageFeature, LanguageVersionSettings>>("unsupportedFeature")
        }
        val UNSUPPORTED_SUSPEND_TEST by error<PsiElement>()
        val NEW_INFERENCE_ERROR by error<PsiElement> {
            parameter<String>("error")
        }
        val ESCAPING_CAPTURED_VARIABLE by warning<KtElement> {
            parameter<FirPropertySymbol>("variable")
        }
    }

    val Miscellaneous by object : DiagnosticGroup("Miscellaneous") {
        val OTHER_ERROR by error<PsiElement>()

        val OTHER_ERROR_WITH_REASON by error<PsiElement> {
            parameter<String>("reason")
        }
    }

    val GENERAL_SYNTAX by object : DiagnosticGroup("General syntax") {
        val ILLEGAL_CONST_EXPRESSION by error<PsiElement>()
        val ILLEGAL_UNDERSCORE by error<PsiElement>()
        val EXPRESSION_EXPECTED by error<PsiElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
        val ASSIGNMENT_IN_EXPRESSION_CONTEXT by error<KtBinaryExpression>()
        val BREAK_OR_CONTINUE_OUTSIDE_A_LOOP by error<PsiElement>()
        val NOT_A_LOOP_LABEL by error<PsiElement>()
        val BREAK_OR_CONTINUE_JUMPS_ACROSS_FUNCTION_BOUNDARY by error<KtExpressionWithLabel>()
        val VARIABLE_EXPECTED by error<PsiElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
        val DELEGATION_IN_INTERFACE by error<PsiElement>()
        val DELEGATION_NOT_TO_INTERFACE by error<PsiElement>()
        val NESTED_CLASS_NOT_ALLOWED by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<String>("declaration")
        }
        val NESTED_CLASS_NOT_ALLOWED_IN_LOCAL by deprecationError<KtNamedDeclaration>(
            LanguageFeature.ForbidCompanionInLocalInnerClass,
            PositioningStrategyKind.DECLARATION_NAME
        ) {
            parameter<String>("declaration")
        }
        val INCORRECT_CHARACTER_LITERAL by error<PsiElement>()
        val EMPTY_CHARACTER_LITERAL by error<PsiElement>()
        val TOO_MANY_CHARACTERS_IN_CHARACTER_LITERAL by error<PsiElement>()
        val ILLEGAL_ESCAPE by error<PsiElement>()
        val INT_LITERAL_OUT_OF_RANGE by error<PsiElement>()
        val INT_LITERAL_WITH_LEADING_ZEROS by error<PsiElement>()
        val FLOAT_LITERAL_OUT_OF_RANGE by error<PsiElement>()
        val WRONG_LONG_SUFFIX by error<KtElement>(PositioningStrategyKind.LONG_LITERAL_SUFFIX)
        val UNSIGNED_LITERAL_WITHOUT_DECLARATIONS_ON_CLASSPATH by error<KtElement>()
        val DIVISION_BY_ZERO by warning<KtExpression>()
        val TRIM_MARGIN_BLANK_PREFIX by warning<KtExpression>()
        val VAL_OR_VAR_ON_LOOP_PARAMETER by error<KtParameter>(PositioningStrategyKind.VAL_OR_VAR_NODE) {
            parameter<String>("valOrVar")
        }
        val VAL_OR_VAR_ON_FUN_PARAMETER by error<KtParameter>(PositioningStrategyKind.VAL_OR_VAR_NODE) {
            parameter<String>("valOrVar")
        }
        val VAL_OR_VAR_ON_CATCH_PARAMETER by error<KtParameter>(PositioningStrategyKind.VAL_OR_VAR_NODE) {
            parameter<String>("valOrVar")
        }
        val VAL_OR_VAR_ON_SECONDARY_CONSTRUCTOR_PARAMETER by error<KtParameter>(PositioningStrategyKind.VAL_OR_VAR_NODE) {
            parameter<String>("valOrVar")
        }
        val INNER_ON_TOP_LEVEL_SCRIPT_CLASS by deprecationError<PsiElement>(LanguageFeature.ProhibitScriptTopLevelInnerClasses)
        val ERROR_SUPPRESSION by warning<PsiElement> {
            parameter<String>("diagnosticName")
        }
        val MISSING_CONSTRUCTOR_KEYWORD by error<PsiElement>()
        val REDUNDANT_INTERPOLATION_PREFIX by warning<PsiElement>()
        val WRAPPED_LHS_IN_ASSIGNMENT by deprecationError<PsiElement>(
            LanguageFeature.ForbidParenthesizedLhsInAssignments,
            PositioningStrategyKind.OUTERMOST_PARENTHESES_IN_ASSIGNMENT_LHS,
        )
        val PARENTHESIZED_PACKAGE_QUALIFIER by deprecationError<PsiElement>(
            LanguageFeature.ForbidAnnotationsTypeArgumentsAndParenthesesForPackageQualifier,
        )
        val KOTLIN_PACKAGE_USAGE by error<PsiElement>()
        val UNSUPPORTED_ARRAY_LITERAL_OUTSIDE_OF_ANNOTATION by deprecationError<PsiElement>(
            LanguageFeature.ForbidArrayLiteralsInNonAnnotationContexts,
        )
    }

    val UNRESOLVED by object : DiagnosticGroup("Unresolved") {
        val UNRESOLVED_REFERENCE by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<String>("reference")
            parameter<String?>("operator")
            parameter<ConeReceiverInfo?>("receiverType")
        }
        val UNRESOLVED_REFERENCE_WRONG_RECEIVER by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("candidate")
            parameter<String?>("operator")
            parameter<ConeKotlinType>("actualType")
        }
        val INACCESSIBLE_OUTER_CLASS_RECEIVER by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirBasedSymbol<*>>("symbol")
        }
        val UNRESOLVED_IMPORT by error<PsiElement>(PositioningStrategyKind.IMPORT_LAST_NAME) {
            parameter<String>("reference")
        }

        val INVISIBLE_REFERENCE by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("reference")
            parameter<Visibility>("visible")
            parameter<ClassId?>("containingDeclaration")
        }
        val INVISIBLE_REFERENCE_WARNING by warning<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("reference")
            parameter<Visibility>("visible")
            parameter<ClassId?>("containingDeclaration")
        }
        val INVISIBLE_SETTER by error<PsiElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<FirPropertySymbol>("property")
            parameter<Visibility>("visibility")
            parameter<CallableId>("callableId")
        }

        val UNRESOLVED_LABEL by error<PsiElement>(PositioningStrategyKind.LABEL)
        val AMBIGUOUS_LABEL by error<PsiElement>(PositioningStrategyKind.LABEL)
        val LABEL_NAME_CLASH by warning<PsiElement>(PositioningStrategyKind.LABEL)
        val DESERIALIZATION_ERROR by error<PsiElement>()
        val ERROR_FROM_JAVA_RESOLUTION by error<PsiElement>()
        val MISSING_STDLIB_CLASS by error<PsiElement>()
        val NO_THIS by error<PsiElement>()
        val API_NOT_AVAILABLE by error<PsiElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<ApiVersion>("sinceKotlinVersion")
            parameter<ApiVersion>("currentVersion")
        }

        val PLACEHOLDER_PROJECTION_IN_QUALIFIER by error<PsiElement>()
        val PLACEHOLDER_PROJECTION_IN_TYPEREF by error<PsiElement>()

        val DUPLICATE_PARAMETER_NAME_IN_FUNCTION_TYPE by error<PsiElement>()

        val MISSING_DEPENDENCY_CLASS by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ConeKotlinType>("type")
        }
        val MISSING_DEPENDENCY_CLASS_IN_EXPRESSION_TYPE by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ConeKotlinType>("type")
        }
        val MISSING_DEPENDENCY_CLASS_IN_PARAMETER_WITH_DEFAULT_VALUE by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ConeKotlinType>("type")
        }
        val MISSING_DEPENDENCY_SUPERCLASS by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<FqName>("missingTypeConstructorName")
            parameter<FqName>("declarationTypeConstructorName")
        }
        val MISSING_DEPENDENCY_SUPERCLASS_WARNING by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<FqName>("missingTypeConstructorName")
            parameter<FqName>("declarationTypeConstructorName")
        }
        val MISSING_DEPENDENCY_CLASS_IN_LAMBDA_PARAMETER by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ConeKotlinType>("type")
            parameter<Name>("parameterName")
        }
        val MISSING_DEPENDENCY_CLASS_IN_LAMBDA_RECEIVER by warning<PsiElement> {
            parameter<ConeKotlinType>("type")
        }
        val MISSING_DEPENDENCY_CLASS_IN_TYPEALIAS by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ConeKotlinType>("missingType")
            parameter<ConeKotlinType>("declarationType")
        }
        val MISSING_DEPENDENCY_IN_INFERRED_TYPE_ANNOTATION by deprecationError<PsiElement>(
            LanguageFeature.ForbidImplicitTypeAnnotationWithMissingDependency,
            PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED
        ) {
            parameter<ConeKotlinType>("type")
        }
        val ROOT_IDE_PACKAGE_DEPRECATED by warning<PsiElement>(PositioningStrategyKind.DEFAULT)

        val SMARTCAST_TO_TYPE_VARIABLE by warning<PsiElement>()
    }

    val CALL_RESOLUTION by object : DiagnosticGroup("Call resolution") {
        val CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS by error<KtExpression>()
        val NO_CONSTRUCTOR by error<PsiElement>(PositioningStrategyKind.VALUE_ARGUMENTS_LIST)
        val NO_IMPLICIT_DEFAULT_CONSTRUCTOR_ON_EXPECT_CLASS by error<PsiElement>(PositioningStrategyKind.SUPERTYPES_LIST)
        val FUNCTION_CALL_EXPECTED by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<String>("functionName")
            parameter<Boolean>("hasValueParameters")
        }
        val ILLEGAL_SELECTOR by error<PsiElement>()
        val NO_RECEIVER_ALLOWED by error<PsiElement>()
        val FUNCTION_EXPECTED by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<String>("expression")
            parameter<ConeKotlinType>("type")
        }
        val INTERFACE_AS_FUNCTION by error<PsiElement> {
            parameter<FirRegularClassSymbol>("classSymbol")
        }
        val EXPECT_CLASS_AS_FUNCTION by error<PsiElement> {
            parameter<FirRegularClassSymbol>("classSymbol")
        }
        val INNER_CLASS_CONSTRUCTOR_NO_RECEIVER by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirRegularClassSymbol>("classSymbol")
        }
        val PLUGIN_AMBIGUOUS_INTERCEPTED_SYMBOL by error<PsiElement> {
            parameter<List<String>>("names")
        }
        val RESOLUTION_TO_CLASSIFIER by error<PsiElement> {
            parameter<FirRegularClassSymbol>("classSymbol")
        }
        val AMBIGUOUS_ALTERED_ASSIGN by error<PsiElement> {
            parameter<List<String?>>("altererNames")
        }
        val SELF_CALL_IN_NESTED_OBJECT_CONSTRUCTOR_ERROR by error<PsiElement>()
        val AMBIGUOUS_COLLECTION_LITERAL by error<KtCollectionLiteralExpression> {
            parameter<List<FirRegularClassSymbol>>("candidatesWithOf")
        }
        val UNRESOLVED_COLLECTION_LITERAL by error<KtCollectionLiteralExpression> {
            parameter<ConeKotlinType>("incompatibleBound")
        }
        val IMPLICIT_PROPERTY_TYPE_MAKES_BEHAVIOR_ORDER_DEPENDANT by warning<KtExpression>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<FirPropertySymbol>("property")
        }
        val IMPLICIT_PROPERTY_TYPE_MAKES_BEHAVIOR_ORDER_DEPENDANT_ERROR by error<KtExpression>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<FirPropertySymbol>("property")
        }
    }

    val SUPER by object : DiagnosticGroup("Super") {
        val SUPER_IS_NOT_AN_EXPRESSION by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val SUPER_NOT_AVAILABLE by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val ABSTRACT_SUPER_CALL by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val INSTANCE_ACCESS_BEFORE_SUPER_CALL by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<String>("target")
        }
        val SUPER_CALL_WITH_DEFAULT_PARAMETERS by error<PsiElement> {
            parameter<String>("name")
        }
    }

    val SUPERTYPES by object : DiagnosticGroup("Supertypes") {
        val NOT_A_SUPERTYPE by error<PsiElement>()
        val TYPE_ARGUMENTS_REDUNDANT_IN_SUPER_QUALIFIER by warning<KtElement>()
        val SUPERCLASS_NOT_ACCESSIBLE_FROM_INTERFACE by error<PsiElement>()
        val SUPERTYPE_INITIALIZED_IN_INTERFACE by error<KtElement>()
        val INTERFACE_WITH_SUPERCLASS by error<KtElement>()
        val FINAL_SUPERTYPE by error<KtElement>()
        val CLASS_CANNOT_BE_EXTENDED_DIRECTLY by error<KtElement> {
            parameter<FirRegularClassSymbol>("classSymbol")
        }
        val SUPERTYPE_IS_EXTENSION_OR_CONTEXT_FUNCTION_TYPE by error<KtElement>()
        val SINGLETON_IN_SUPERTYPE by error<KtElement>()
        val NULLABLE_SUPERTYPE by error<KtElement>(PositioningStrategyKind.QUESTION_MARK_BY_TYPE)
        val NULLABLE_SUPERTYPE_THROUGH_TYPEALIAS by deprecationError<KtElement>(LanguageFeature.ProhibitNullableTypeThroughTypealias)
        val MANY_CLASSES_IN_SUPERTYPE_LIST by error<KtElement>()
        val SUPERTYPE_APPEARS_TWICE by error<KtElement>()
        val CLASS_IN_SUPERTYPE_FOR_ENUM by error<KtElement>()
        val SEALED_SUPERTYPE by error<KtElement>()
        val SEALED_SUPERTYPE_IN_LOCAL_CLASS by error<KtElement> {
            parameter<String>("declarationType")
            parameter<ClassKind>("sealedClassKind")
        }
        val SEALED_INHERITOR_IN_DIFFERENT_PACKAGE by error<KtElement>()
        val SEALED_INHERITOR_IN_DIFFERENT_MODULE by error<KtElement>()
        val CLASS_INHERITS_JAVA_SEALED_CLASS by error<KtElement>()
        val UNSUPPORTED_SEALED_FUN_INTERFACE by error<PsiElement>()
        val SUPERTYPE_NOT_A_CLASS_OR_INTERFACE by error<KtElement> {
            parameter<String>("reason")
        }
        val UNSUPPORTED_INHERITANCE_FROM_JAVA_MEMBER_REFERENCING_KOTLIN_FUNCTION by error<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirBasedSymbol<*>>("symbol")
        }
        val CYCLIC_INHERITANCE_HIERARCHY by error<PsiElement>()
        val PROJECTION_IN_IMMEDIATE_ARGUMENT_TO_SUPERTYPE by error<KtModifierListOwner>(PositioningStrategyKind.VARIANCE_MODIFIER)
        val INCONSISTENT_TYPE_PARAMETER_VALUES by error<KtClassOrObject>(PositioningStrategyKind.SUPERTYPES_LIST) {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<FirClassSymbol<*>>("type")
            parameter<Collection<ConeKotlinType>>("bounds")
        }
        val INCONSISTENT_TYPE_PARAMETER_BOUNDS by error<PsiElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<FirClassSymbol<*>>("type")
            parameter<Collection<ConeKotlinType>>("bounds")
        }
        val AMBIGUOUS_SUPER by error<KtSuperExpression> {
            parameter<List<ConeKotlinType>>("candidates")
        }
    }

    val CONSTRUCTOR_PROBLEMS by object : DiagnosticGroup("Constructor problems") {
        val CONSTRUCTOR_IN_OBJECT by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val CONSTRUCTOR_IN_INTERFACE by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val NON_PRIVATE_CONSTRUCTOR_IN_ENUM by error<PsiElement>()
        val NON_PRIVATE_OR_PROTECTED_CONSTRUCTOR_IN_SEALED by error<PsiElement>()
        val CYCLIC_CONSTRUCTOR_DELEGATION_CALL by error<PsiElement>()
        val PRIMARY_CONSTRUCTOR_DELEGATION_CALL_EXPECTED by error<PsiElement>(PositioningStrategyKind.SECONDARY_CONSTRUCTOR_DELEGATION_CALL)
        val PROTECTED_CONSTRUCTOR_NOT_IN_SUPER_CALL by error<KtExpression> {
            parameter<FirBasedSymbol<*>>("symbol")
        }

        // TODO: change it to KtSuperTypeEntry when possible (after re-targeter implementation)
        val SUPERTYPE_NOT_INITIALIZED by error<KtElement>()
        val SUPERTYPE_INITIALIZED_WITHOUT_PRIMARY_CONSTRUCTOR by error<PsiElement>()
        val DELEGATION_SUPER_CALL_IN_ENUM_CONSTRUCTOR by error<PsiElement>()
        val EXPLICIT_DELEGATION_CALL_REQUIRED by error<PsiElement>(PositioningStrategyKind.SECONDARY_CONSTRUCTOR_DELEGATION_CALL)
        val SEALED_CLASS_CONSTRUCTOR_CALL by error<PsiElement>()

        val DATA_CLASS_CONSISTENT_COPY_AND_EXPOSED_COPY_ARE_INCOMPATIBLE_ANNOTATIONS by error<KtAnnotationEntry>()
        val DATA_CLASS_CONSISTENT_COPY_WRONG_ANNOTATION_TARGET by error<KtAnnotationEntry>()

        val DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED by deprecationError<KtPrimaryConstructor>(
            LanguageFeature.ErrorAboutDataClassCopyVisibilityChange,
            PositioningStrategyKind.VISIBILITY_MODIFIER
        )

        val DATA_CLASS_INVISIBLE_COPY_USAGE by deprecationError<KtNameReferenceExpression>(
            LanguageFeature.ErrorAboutDataClassCopyVisibilityChange
        )

        // TODO: Consider creating a parameter list position strategy and report on the parameter list instead
        val DATA_CLASS_WITHOUT_PARAMETERS by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val DATA_CLASS_VARARG_PARAMETER by error<KtParameter>()
        val DATA_CLASS_NOT_PROPERTY_PARAMETER by error<KtParameter>()
    }

    val ANNOTATIONS by object : DiagnosticGroup("Annotations") {
        val ANNOTATION_ARGUMENT_KCLASS_LITERAL_OF_TYPE_PARAMETER_ERROR by error<KtExpression>()
        val ANNOTATION_ARGUMENT_MUST_BE_CONST by error<KtExpression>()
        val ANNOTATION_ARGUMENT_MUST_BE_ENUM_CONST by error<KtExpression>()
        val ANNOTATION_ARGUMENT_MUST_BE_KCLASS_LITERAL by error<KtExpression>()
        val ANNOTATION_ARGUMENT_WITH_CONTROL_FLOW_NOT_SUPPORTED by error<KtExpression>()
        val ANNOTATION_CLASS_MEMBER by error<PsiElement>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val ANNOTATION_PARAMETER_DEFAULT_VALUE_MUST_BE_CONSTANT by error<KtExpression>()
        val INVALID_TYPE_OF_ANNOTATION_MEMBER by error<KtElement>()
        val PROJECTION_IN_TYPE_OF_ANNOTATION_MEMBER by deprecationError<KtTypeReference>(LanguageFeature.ForbidProjectionsInAnnotationProperties)
        val LOCAL_ANNOTATION_CLASS_ERROR by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME)
        val MISSING_VAL_ON_ANNOTATION_PARAMETER by error<KtParameter>()
        val NON_CONST_VAL_USED_IN_CONSTANT_EXPRESSION by error<KtExpression>()
        val CYCLE_IN_ANNOTATION_PARAMETER_ERROR by error<KtParameter>()
        val ANNOTATION_CLASS_CONSTRUCTOR_CALL by error<KtElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
        val ENUM_CLASS_CONSTRUCTOR_CALL by error<KtElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
        val NOT_AN_ANNOTATION_CLASS by error<PsiElement> {
            parameter<String>("annotationName")
        }
        val NULLABLE_TYPE_OF_ANNOTATION_MEMBER by error<KtElement>()
        val VAR_ANNOTATION_PARAMETER by error<KtParameter>(PositioningStrategyKind.VAL_OR_VAR_NODE)
        val SUPERTYPES_FOR_ANNOTATION_CLASS by error<KtClass>(PositioningStrategyKind.SUPERTYPES_LIST)
        val ANNOTATION_USED_AS_ANNOTATION_ARGUMENT by error<KtAnnotationEntry>()
        val ANNOTATION_ON_ANNOTATION_ARGUMENT by error<KtAnnotationEntry>()
        val ILLEGAL_KOTLIN_VERSION_STRING_VALUE by error<KtExpression>()
        val NEWER_VERSION_IN_SINCE_KOTLIN by warning<KtExpression> {
            parameter<String>("specifiedVersion")
        }
        val DEPRECATED_SINCE_KOTLIN_WITH_UNORDERED_VERSIONS by error<PsiElement>()
        val DEPRECATED_SINCE_KOTLIN_WITHOUT_ARGUMENTS by error<PsiElement>()
        val DEPRECATED_SINCE_KOTLIN_WITHOUT_DEPRECATED by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val DEPRECATED_SINCE_KOTLIN_WITH_DEPRECATED_LEVEL by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val DEPRECATED_SINCE_KOTLIN_OUTSIDE_KOTLIN_SUBPACKAGE by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)

        val KOTLIN_ACTUAL_ANNOTATION_HAS_NO_EFFECT_IN_KOTLIN by error<KtElement>()

        val DEPRECATION_ERROR by error<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("reference")
            parameter<String>("message")
            isSuppressible = true
        }
        val DEPRECATION by warning<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("reference")
            parameter<String>("message")
        }

        val DEPRECATION_ERROR_MIGRATION_PERIOD_WARNING by warning<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("reference")
            parameter<String>("message")
            parameter<LanguageFeature>("migrationLanguageFeature")
        }

        val OVERRIDE_DEPRECATION by warning<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<Symbol>("overridenSymbol")
            parameter<FirDeprecationInfo>("deprecationInfo")
        }

        val EXTENDING_AN_ANNOTATION_CLASS by deprecationError<PsiElement>(
            LanguageFeature.ProhibitExtendingAnnotationClasses,
            PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT,
        ) {
            parameter<FirRegularClassSymbol>("annotationSymbol")
        }

        val TYPEALIAS_EXPANSION_DEPRECATION_ERROR by error<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("alias")
            parameter<Symbol>("reference")
            parameter<String>("message")
            isSuppressible = true
        }
        val TYPEALIAS_EXPANSION_DEPRECATION by warning<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("alias")
            parameter<Symbol>("reference")
            parameter<String>("message")
        }

        val VERSION_REQUIREMENT_DEPRECATION_ERROR by error<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("reference")
            parameter<VersionRequirement.Version>("version")
            parameter<String>("currentVersion")
            parameter<String>("message")
        }
        val VERSION_REQUIREMENT_DEPRECATION by warning<PsiElement>(PositioningStrategyKind.DEPRECATION) {
            parameter<Symbol>("reference")
            parameter<VersionRequirement.Version>("version")
            parameter<String>("currentVersion")
            parameter<String>("message")
        }

        val REDUNDANT_ANNOTATION by warning<KtAnnotationEntry> {
            parameter<ClassId>("annotation")
        }

        val ANNOTATION_ON_SUPERCLASS_ERROR by error<KtAnnotationEntry>()
        val RESTRICTED_RETENTION_FOR_EXPRESSION_ANNOTATION_ERROR by error<PsiElement>()

        val WRONG_ANNOTATION_TARGET by error<KtAnnotationEntry> {
            parameter<String>("actualTarget")
            parameter<Collection<KotlinTarget>>("allowedTargets")
        }
        val WRONG_ANNOTATION_TARGET_WARNING by warning<KtAnnotationEntry> {
            parameter<String>("actualTarget")
            parameter<Collection<KotlinTarget>>("allowedTargets")
        }
        val WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET by error<KtAnnotationEntry> {
            parameter<String>("actualTarget")
            parameter<String>("useSiteTarget")
            parameter<Collection<KotlinTarget>>("allowedTargets")
        }
        val ANNOTATION_WITH_USE_SITE_TARGET_ON_EXPRESSION by deprecationError<KtAnnotationEntry>(
            LanguageFeature.ForbidAnnotationsWithUseSiteTargetOnExpressions
        )

        val INAPPLICABLE_TARGET_ON_PROPERTY by error<KtAnnotationEntry> {
            parameter<String>("useSiteDescription")
        }
        val INAPPLICABLE_TARGET_ON_PROPERTY_WARNING by warning<KtAnnotationEntry> {
            parameter<String>("useSiteDescription")
        }
        val INAPPLICABLE_TARGET_PROPERTY_IMMUTABLE by error<KtAnnotationEntry> {
            parameter<String>("useSiteDescription")
        }
        val INAPPLICABLE_TARGET_PROPERTY_HAS_NO_DELEGATE by error<KtAnnotationEntry>()
        val INAPPLICABLE_TARGET_PROPERTY_HAS_NO_BACKING_FIELD by error<KtAnnotationEntry>()
        val INAPPLICABLE_PARAM_TARGET by error<KtAnnotationEntry>()
        val INAPPLICABLE_FILE_TARGET by error<KtAnnotationEntry>(PositioningStrategyKind.ANNOTATION_USE_SITE)
        val INAPPLICABLE_ALL_TARGET by error<KtAnnotationEntry>(PositioningStrategyKind.ANNOTATION_USE_SITE) {
            parameter<String>("inapplicableTargetDescription")
        }
        val INAPPLICABLE_ALL_TARGET_IN_MULTI_ANNOTATION by error<KtAnnotationEntry>()

        val REPEATED_ANNOTATION by error<PsiElement>()
        val REPEATED_ANNOTATION_WARNING by warning<PsiElement>()
        val REDUNDANT_ANNOTATION_TARGET by warning<KtAnnotationEntry> {
            parameter<String>("useSiteDescription")
        }

        val NOT_A_CLASS by error<PsiElement>()

        val WRONG_EXTENSION_FUNCTION_TYPE by error<KtAnnotationEntry>()
        val ANNOTATION_IN_WHERE_CLAUSE_ERROR by error<KtAnnotationEntry>()
        val ANNOTATION_IN_CONTRACT_ERROR by error<KtElement>()

        val AMBIGUOUS_ANNOTATION_ARGUMENT by error<PsiElement> {
            parameter<List<FirBasedSymbol<*>>>("symbols")
        }

        val COMPILER_REQUIRED_ANNOTATION_ARGUMENT_MUST_BE_LITERAL by deprecationError<KtExpression>(LanguageFeature.ForbidNonLiteralStringArgumentsForCompilerRequiredAnnotationParameters) {
            parameter<Name>("name")
        }

        val VOLATILE_ON_VALUE by error<KtAnnotationEntry>()
        val VOLATILE_ON_DELEGATE by error<KtAnnotationEntry>()

        val NON_INTERNAL_PUBLISHED_API by error<KtElement>()

        val NON_SOURCE_ANNOTATION_ON_INLINED_LAMBDA_EXPRESSION by error<KtAnnotationEntry>()

        val POTENTIALLY_NON_REPORTED_ANNOTATION by warning<KtAnnotationEntry>()

        val ANNOTATION_WILL_BE_APPLIED_ALSO_TO_PROPERTY_OR_FIELD by warning<KtAnnotationEntry> {
            parameter<String>("useSiteDescription")
        }
        val ANNOTATIONS_ON_BLOCK_LEVEL_EXPRESSION_ON_THE_SAME_LINE by warning<PsiElement>()

        val IGNORABILITY_ANNOTATIONS_WITH_CHECKER_DISABLED by error<KtAnnotationEntry>()

        val DSL_MARKER_PROPAGATES_TO_MANY by warning<KtAnnotationEntry>()

        val DSL_MARKER_APPLIED_TO_WRONG_TARGET by warning<KtAnnotationEntry> {
            parameter<FirRegularClassSymbol>("dslMarkerSymbol")
            parameter<String>("actualTarget")
        }

        val INAPPLICABLE_EAGER_INITIALIZATION by deprecationError<KtElement>(ForbidNonTopLevelEagerInitialization)
    }

    val EQUALITY_BOUND by object : DiagnosticGroup("EqualityBound") {
        val UNRESOLVED_EQUALITY_BOUND_ARGUMENT by error<KtExpression>()
        val AMBIGUOUSLY_RESOLVED_EQUALITY_BOUND_ARGUMENT by error<KtExpression> {
            parameter<List<ConeKotlinType>>("candidates")
        }
        val EQUALITY_BOUND_ARGUMENT_EXPANDS_TO_NON_STAR_PROJECTED by error<KtExpression> {
            parameter<ConeKotlinType>("expandedType")
        }
        val EQUALITY_BOUND_MISMATCH_ON_INHERITANCE by error<KtDeclaration> {
            parameter<FirCallableSymbol<*>>("overridingDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }
        val EQUALITY_BOUND_MISMATCH_BY_DELEGATION by error<KtDeclaration> {
            parameter<FirCallableSymbol<*>>("delegateDeclaration")
            parameter<FirCallableSymbol<*>>("baseDeclaration")
        }
        val INHERITED_INTERSECTION_EQUALITY_BOUND by error<KtDeclaration> {
            parameter<FirCallableSymbol<*>>("declaration")
            parameter<ConeKotlinType>("candidates")
        }
        val EQUALITY_BOUND_NOT_SUPERTYPE_OF_CONTAINING_CLASS by error<KtExpression> {
            parameter<ConeKotlinType>("equalityBoundType")
            parameter<ConeKotlinType>("receiverType")
        }
        val EQUALITY_NOT_APPLICABLE_BY_EQUALITY_BOUNDS by warning<KtExpression> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
            parameter<String>("leftIsEqualityBound")
            parameter<String>("rightIsEqualityBound")
        }
        val EQUALITY_SUSPICIOUS_BY_EQUALITY_BOUNDS by warning<KtExpression> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
            parameter<ConeKotlinType>("leftEqualityBound")
            parameter<ConeKotlinType>("rightEqualityBound")
        }
    }

    val OPT_IN by object : DiagnosticGroup("OptIn") {
        val OPT_IN_USAGE by warning<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ClassId>("optInMarkerClassId")
            parameter<String>("message")
        }
        val OPT_IN_USAGE_ERROR by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ClassId>("optInMarkerClassId")
            parameter<String>("message")
            isSuppressible = true
        }
        val OPT_IN_TO_INHERITANCE by warning<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ClassId>("optInMarkerClassId")
            parameter<String>("message")
        }
        val OPT_IN_TO_INHERITANCE_ERROR by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ClassId>("optInMarkerClassId")
            parameter<String>("message")
            isSuppressible = true
        }
        val OPT_IN_OVERRIDE by warning<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<ClassId>("optInMarkerClassId")
            parameter<String>("message")
        }
        val OPT_IN_OVERRIDE_ERROR by error<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<ClassId>("optInMarkerClassId")
            parameter<String>("message")
            isSuppressible = true
        }

        val OPT_IN_CAN_ONLY_BE_USED_AS_ANNOTATION by error<PsiElement>()
        val OPT_IN_MARKER_CAN_ONLY_BE_USED_AS_ANNOTATION_OR_ARGUMENT_IN_OPT_IN by error<PsiElement>()

        val OPT_IN_WITHOUT_ARGUMENTS by warning<KtAnnotationEntry>()
        val OPT_IN_ARGUMENT_IS_NOT_MARKER by warning<KtClassLiteralExpression> {
            parameter<ClassId>("notMarkerClassId")
        }
        val OPT_IN_MARKER_WITH_WRONG_TARGET by error<KtAnnotationEntry> {
            parameter<String>("target")
        }
        val OPT_IN_MARKER_WITH_WRONG_RETENTION by error<KtAnnotationEntry>()

        val OPT_IN_MARKER_ON_WRONG_TARGET by error<KtAnnotationEntry> {
            parameter<String>("target")
        }
        val OPT_IN_MARKER_ON_OVERRIDE by error<KtAnnotationEntry>()
        val OPT_IN_MARKER_ON_OVERRIDE_WARNING by warning<KtAnnotationEntry>()

        val SUBCLASS_OPT_IN_INAPPLICABLE by error<KtAnnotationEntry> {
            parameter<String>("target")
        }
        val SUBCLASS_OPT_IN_ARGUMENT_IS_NOT_MARKER by error<KtClassLiteralExpression> {
            parameter<ClassId>("notMarkerClassId")
        }
    }

    val EXPOSED_VISIBILITY by object : DiagnosticGroup("Exposed visibility") {
        val EXPOSED_TYPEALIAS_EXPANDED_TYPE by exposedVisibilityError<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val EXPOSED_FUNCTION_RETURN_TYPE by exposedVisibilityError<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val EXPOSED_RECEIVER_TYPE by exposedVisibilityError<KtElement>()
        val EXPOSED_PROPERTY_TYPE by exposedVisibilityError<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val EXPOSED_PROPERTY_TYPE_IN_CONSTRUCTOR_ERROR by exposedVisibilityError<KtNamedDeclaration>(
            PositioningStrategyKind.DECLARATION_NAME
        )
        val EXPOSED_PARAMETER_TYPE by exposedVisibilityError<KtParameter>(/* // NB: for parameter FE 1.0 reports not on a name for some reason */)
        val EXPOSED_SUPER_INTERFACE by exposedVisibilityError<KtElement>()
        val EXPOSED_SUPER_CLASS by exposedVisibilityError<KtElement>()
        val EXPOSED_TYPE_PARAMETER_BOUND by exposedVisibilityError<KtElement>()
        val EXPOSED_TYPE_PARAMETER_BOUND_DEPRECATION_WARNING by exposedVisibilityWarning<KtElement>()
    }

    val MODIFIERS by object : DiagnosticGroup("Modifiers") {
        val REPEATED_MODIFIER by error<PsiElement> {
            parameter<String>("modifier")
        }

        val WRONG_MODIFIER_TARGET by error<PsiElement> {
            parameter<String>("modifier")
            parameter<String>("target")
        }
        val WRONG_MODIFIER_CONTAINING_DECLARATION by error<PsiElement> {
            parameter<String>("modifier")
            parameter<String>("target")
        }

        val DEPRECATED_MODIFIER by error<PsiElement> {
            parameter<String>("deprecatedModifier")
            parameter<String>("actualModifier")
        }
        val DEPRECATED_MODIFIER_FOR_TARGET by warning<PsiElement> {
            parameter<String>("deprecatedModifier")
            parameter<String>("target")
        }
        val DEPRECATED_MODIFIER_CONTAINING_DECLARATION by warning<PsiElement> {
            parameter<String>("modifier")
            parameter<String>("target")
        }

        val INCOMPATIBLE_MODIFIERS by error<PsiElement> {
            parameter<String>("modifier1")
            parameter<String>("modifier2")
        }
        val DEPRECATED_MODIFIER_PAIR by warning<PsiElement> {
            parameter<String>("deprecatedModifier")
            parameter<String>("conflictingModifier")
        }

        val REDUNDANT_MODIFIER by warning<PsiElement> {
            parameter<String>("redundantModifier")
            parameter<String>("conflictingModifier")
        }
        val REDUNDANT_MODIFIER_FOR_TARGET by warning<PsiElement> {
            parameter<String>("redundantModifier")
            parameter<String>("target")
        }

        val INFIX_MODIFIER_REQUIRED by error<PsiElement> {
            parameter<FirNamedFunctionSymbol>("functionSymbol")
        }
        val OPERATOR_MODIFIER_REQUIRED by error<PsiElement> {
            parameter<FirNamedFunctionSymbol>("functionSymbol")
        }

        val INAPPLICABLE_INFIX_MODIFIER by error<PsiElement>(PositioningStrategyKind.INFIX_MODIFIER)
        val INAPPLICABLE_OPERATOR_MODIFIER by error<PsiElement>(PositioningStrategyKind.OPERATOR_MODIFIER) {
            parameter<String>("message")
        }
        val INAPPLICABLE_OPERATOR_MODIFIER_WARNING by warning<PsiElement>(PositioningStrategyKind.OPERATOR_MODIFIER) {
            parameter<String>("message")
            parameter<LanguageFeature>("deprecatingFeature")
        }
        val INAPPLICABLE_LATEINIT_MODIFIER by error<KtModifierListOwner>(PositioningStrategyKind.LATEINIT_MODIFIER) {
            parameter<String>("reason")
        }

        val POTENTIALLY_NULLABLE_RETURN_TYPE_OF_OPERATOR_OF by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_NAME)
        val NULLABLE_RETURN_TYPE_OF_OPERATOR_OF by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_RETURN_TYPE)
        val RETURN_TYPE_MISMATCH_OF_OPERATOR_OF by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_RETURN_TYPE) {
            parameter<FirRegularClassSymbol>("outerClass")
        }

        val NO_VARARG_OVERLOAD_OF_OPERATOR_OF by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val MULTIPLE_VARARG_OVERLOADS_OF_OPERATOR_OF by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)

        val INCONSISTENT_RETURN_TYPES_IN_OF_OVERLOADS by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_RETURN_TYPE) {
            parameter<ConeKotlinType>("mainOverloadType")
        }
        val INCONSISTENT_PARAMETER_TYPES_IN_OF_OVERLOADS by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<ConeKotlinType>("mainParameterType")
        }
        val INCONSISTENT_VISIBILITY_IN_OF_OVERLOADS by error<KtNamedFunction>(PositioningStrategyKind.VISIBILITY_MODIFIER) {
            parameter<Visibility>("mainVisibility")
        }
        val INCONSISTENT_SUSPEND_IN_OF_OVERLOADS by error<KtNamedFunction>(PositioningStrategyKind.SUSPEND_MODIFIER) {
            parameter<String>("overloadSuspendability")
            parameter<String>("mainOverloadSuspendability")
        }
        val OF_OVERLOADS_IN_BLOCK_AND_OBJECT by error<KtNamedFunction>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<String>("overloadOrigin")
            parameter<String>("mainOrigin")
        }
        val INCONSISTENT_TYPE_PARAMETERS_IN_OF_OVERLOADS by error<KtNamedFunction>(PositioningStrategyKind.TYPE_PARAMETERS_LIST) {
            parameter<FirNamedFunctionSymbol>("mainOverload")
        }

        val REDUNDANT_OPEN_IN_INTERFACE by warning<KtModifierListOwner>(PositioningStrategyKind.OPEN_MODIFIER)
        val OPERATOR_CALL_ON_CONSTRUCTOR by error<PsiElement> {
            parameter<String>("name")
        }

        val NO_EXPLICIT_VISIBILITY_IN_API_MODE by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_START_TO_NAME)
        val NO_EXPLICIT_VISIBILITY_IN_API_MODE_WARNING by warning<KtDeclaration>(PositioningStrategyKind.DECLARATION_START_TO_NAME)

        val NO_EXPLICIT_RETURN_TYPE_IN_API_MODE by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val NO_EXPLICIT_RETURN_TYPE_IN_API_MODE_WARNING by warning<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME)

        val ANONYMOUS_SUSPEND_FUNCTION by error<KtDeclaration>(PositioningStrategyKind.SUSPEND_MODIFIER)
    }

    val VALUE_CLASSES by object : DiagnosticGroup("Value classes") {
        val VALUE_CLASS_NOT_TOP_LEVEL by error<KtDeclaration>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER)
        val VALUE_CLASS_NOT_FINAL by error<KtDeclaration>(PositioningStrategyKind.MODALITY_MODIFIER)
        val VALUE_CLASS_OPEN by error<KtDeclaration>(PositioningStrategyKind.MODALITY_MODIFIER)
        val ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_VALUE_CLASS by error<KtDeclaration>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER) {
            parameter<String>("modifier")
        }
        val EXPECT_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY by error<KtDeclaration> {
            parameter<String>("modifier")
        }
        val INLINE_CLASS_CONSTRUCTOR_WRONG_PARAMETERS_SIZE by error<KtElement> {
            parameter<String>("prefix")
        }
        val VALUE_CLASS_EMPTY_CONSTRUCTOR by error<KtElement> {
            parameter<String>("prefix")
        }
        val VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER by error<KtParameter> {
            parameter<String>("prefix")
        }
        val ABSTRACT_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER by error<KtParameter>()
        val SEALED_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER by error<KtParameter>()
        val PROPERTY_WITH_BACKING_FIELD_INSIDE_VALUE_CLASS by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val DELEGATED_PROPERTY_INSIDE_VALUE_CLASS by error<PsiElement>()
        val VALUE_CLASS_HAS_INAPPLICABLE_PARAMETER_TYPE by error<KtElement> {
            parameter<String>("prefix")
            parameter<ConeKotlinType>("type")
        }
        val VALUE_CLASS_CANNOT_IMPLEMENT_INTERFACE_BY_DELEGATION by error<PsiElement>()
        val VALUE_CLASS_CANNOT_EXTEND_CLASSES by error<KtElement> {
            parameter<String>("prefix")
        }
        val VALUE_CLASS_CANNOT_EXTEND_IDENTITY_CLASSES by error<KtElement>()
        val VALUE_CLASS_CANNOT_BE_RECURSIVE by error<KtElement>()
        val VALUE_CLASS_CANNOT_BE_RECURSIVE_VIA_TYPE_PARAMETERS by deprecationError<KtElement>(
            LanguageFeature.ForbidValueClassRecursionViaTypeParameters,
        )
        val SECONDARY_CONSTRUCTOR_WITH_BODY_INSIDE_VALUE_CLASS by error<PsiElement>()
        val RESERVED_MEMBER_INSIDE_VALUE_CLASS by error<KtFunction>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<String>("name")
        }
        val RESERVED_MEMBER_FROM_INTERFACE_INSIDE_VALUE_CLASS by error<KtClass>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<String>("interfaceName")
            parameter<String>("methodName")
        }
        val TYPE_ARGUMENT_ON_TYPED_VALUE_CLASS_EQUALS by error<KtElement>()
        val INNER_CLASS_INSIDE_VALUE_CLASS by error<KtDeclaration>(PositioningStrategyKind.INNER_MODIFIER) {
            parameter<String>("prefix")
        }
        val VALUE_CLASS_CANNOT_BE_CLONEABLE by error<KtDeclaration>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER)

        val WILL_BECOME_VALUE_NOT_APPLICABLE by error<KtAnnotationEntry> {
            parameter<String>("target")
        }
        val IDENTITY_BASED_MEMBER_IN_WILL_BECOME_VALUE_CLASS by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<String>("memberName")
        }
        val IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE by warning<KtElement> {
            parameter<ConeKotlinType>("type")
        }
        val IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS by warning<KtElement> {
            parameter<ConeKotlinType>("type")
            parameter<ClassId>("willBecomeValueLikeAnnotation")
        }
        val WILL_BECOME_VALUE_CLASS_NOT_TOP_LEVEL by error<KtDeclaration>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER)
        val WILL_BECOME_VALUE_CLASS_OPEN by error<KtDeclaration>(PositioningStrategyKind.MODALITY_MODIFIER)
        val ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS by error<KtDeclaration>(
            PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER
        )
        val EXPECT_WILL_BECOME_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY by error<KtDeclaration>()
        val WILL_BECOME_VALUE_CLASS_EMPTY_CONSTRUCTOR by error<KtElement>()
        val WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER by error<KtParameter>()
        val ABSTRACT_WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER by error<KtParameter>()
        val SEALED_WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER by error<KtParameter>()
        val WILL_BECOME_VALUE_CLASS_HAS_INAPPLICABLE_PARAMETER_TYPE by error<KtElement> {
            parameter<ConeKotlinType>("type")
        }
        val PROPERTY_WITH_BACKING_FIELD_INSIDE_WILL_BECOME_VALUE_CLASS by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val DELEGATED_PROPERTY_INSIDE_WILL_BECOME_VALUE_CLASS by error<PsiElement>()
        val WILL_BECOME_VALUE_CLASS_CANNOT_IMPLEMENT_INTERFACE_BY_DELEGATION by error<PsiElement>()
        val WILL_BECOME_VALUE_CLASS_CANNOT_EXTEND_IDENTITY_CLASSES by error<KtElement>()
        val WILL_BECOME_VALUE_CLASS_CANNOT_BE_CLONEABLE by error<KtDeclaration>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER)

        val VALUE_CLASS_WITHOUT_JVM_INLINE_ANNOTATION by error<KtDeclaration>(PositioningStrategyKind.VALUE_MODIFIER)
        val INLINE_VALUE_CLASS_WITHOUT_EXPLICIT_INLINE by deprecationError<KtDeclaration>(
            ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms,
            PositioningStrategyKind.VALUE_MODIFIER,
        )
        val JVM_INLINE_WITHOUT_VALUE_CLASS by error<PsiElement>()
        val JVM_INLINE_WITHOUT_VALUE_CLASS_WARNING by warning<PsiElement>()
        val REDUNDANT_JVM_INLINE by warning<PsiElement>()
        val JVM_INLINE_ON_VALUE_OBJECT by error<PsiElement>()
    }

    val APPLICABILITY by object : DiagnosticGroup("Applicability") {
        val NONE_APPLICABLE by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<Collection<Pair<Symbol, List<String>>>>("candidates")
            parameter<KtSourceElement?>("callSite")
        }

        val INAPPLICABLE_CANDIDATE by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("candidate")
        }

        val HAS_NEXT_FUNCTION_NONE_APPLICABLE by error<KtExpression> {
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }
        val NEXT_NONE_APPLICABLE by error<KtExpression> {
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }
        val DELEGATE_SPECIAL_FUNCTION_NONE_APPLICABLE by error<KtExpression>(PositioningStrategyKind.PROPERTY_DELEGATE_BY_KEYWORD) {
            parameter<String>("expectedFunctionSignature")
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }

        val TYPE_INFERENCE_ONLY_INPUT_TYPES_ERROR by error<PsiElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }

        val MEMBER_PROJECTED_OUT by error<PsiElement> {
            parameter<ConeKotlinType>("receiver")
            parameter<String>("projection")
            parameter<FirCallableSymbol<*>>("symbol")
        }

        val NO_VALUE_FOR_PARAMETER by error<KtElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<Name>("violatedParameter")
            parameter<ConeKotlinType?>("violatedParameterType")
        }
        val TOO_MANY_ARGUMENTS by error<PsiElement> {
            parameter<FirCallableSymbol<*>>("function")
        }

        val NAMED_PARAMETER_NOT_FOUND by error<KtValueArgument>(PositioningStrategyKind.NAME_OF_NAMED_ARGUMENT) {
            parameter<String>("name")
        }
        val NAME_FOR_AMBIGUOUS_PARAMETER by error<KtValueArgument>(PositioningStrategyKind.NAME_OF_NAMED_ARGUMENT)
        val ARGUMENT_PASSED_TWICE by error<KtValueArgument>(PositioningStrategyKind.NAME_OF_NAMED_ARGUMENT)
        val NAMED_ARGUMENTS_NOT_ALLOWED by error<KtValueArgument>(PositioningStrategyKind.NAME_OF_NAMED_ARGUMENT) {
            parameter<ForbiddenNamedArgumentsTarget>("forbiddenNamedArgumentsTarget")
        }
        val MIXING_NAMED_AND_POSITIONAL_ARGUMENTS by error<PsiElement>()

        // TODO: reset to KtExpression after fixing lambda argument sources
        val VARARG_OUTSIDE_PARENTHESES by error<KtElement>()
        val NON_VARARG_SPREAD by error<LeafPsiElement>()
        val SPREAD_OF_NULLABLE by error<PsiElement>(PositioningStrategyKind.SPREAD_OPERATOR)

        val UNEXPECTED_TRAILING_LAMBDA_ON_A_NEW_LINE by error<PsiElement>()
        val MANY_LAMBDA_EXPRESSION_ARGUMENTS by error<KtLambdaExpression>()

        val ASSIGNING_SINGLE_ELEMENT_TO_VARARG_IN_NAMED_FORM_FUNCTION by deprecationError<KtExpression>(LanguageFeature.ProhibitAssigningSingleElementsToVarargsInNamedForm) {
            parameter<ConeKotlinType>("expectedArrayType")
        }
        val ASSIGNING_SINGLE_ELEMENT_TO_VARARG_IN_NAMED_FORM_ANNOTATION by deprecationError<KtExpression>(LanguageFeature.ProhibitAssigningSingleElementsToVarargsInNamedForm)
        val REDUNDANT_SPREAD_OPERATOR_IN_NAMED_FORM_IN_FUNCTION by warning<KtElement>(PositioningStrategyKind.SPREAD_OPERATOR)
        val REDUNDANT_SPREAD_OPERATOR_IN_NAMED_FORM_IN_ANNOTATION by warning<KtElement>(PositioningStrategyKind.SPREAD_OPERATOR)

        val ILLEGAL_TYPE_ARGUMENT_FOR_VARARG_PARAMETER_WARNING by warning<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ConeKotlinType>("type")
        }

        val NESTED_CLASS_ACCESSED_VIA_INSTANCE_REFERENCE by error<PsiElement> {
            parameter<FirClassLikeSymbol<*>>("symbol")
        }
    }

    val MISMATCHING_TYPES by object : DiagnosticGroup("Mismatching types") {
        val TYPE_MISMATCH by error<PsiElement> {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
            parameter<Boolean>("isMismatchDueToNullability")
        }

        val ARGUMENT_TYPE_MISMATCH by error<PsiElement> {
            parameter<ConeKotlinType>("actualType")
            parameter<ConeKotlinType>("expectedType")
            parameter<Boolean>("isMismatchDueToNullability")
            parameter<FirValueParameterSymbol?>("declaration")
            parameter<FirExpression>("argument")
        }
        val RETURN_TYPE_MISMATCH by error<KtExpression>(PositioningStrategyKind.WHOLE_ELEMENT) {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
            parameter<FirFunction>("targetFunction")
            parameter<Boolean>("isMismatchDueToNullability")
        }
        val EXPECTED_PARAMETER_TYPE_MISMATCH by error<PsiElement> {
            parameter<ConeKotlinType>("actualType")
            parameter<ConeKotlinType>("expectedType")
        }

        // the type argument is KtNamedDeclaration because PSI of FirProperty can be KtParameter in 'for' loops
        val INITIALIZER_TYPE_MISMATCH by error<KtNamedDeclaration>(PositioningStrategyKind.VARIABLE_INITIALIZER) {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
            parameter<Boolean>("isMismatchDueToNullability")
        }

        // KtBackingField is not a KtVariableDeclaration anyway as it's already a `KtNamedDeclaration`
        val FIELD_INITIALIZER_TYPE_MISMATCH by error<KtBackingField>(PositioningStrategyKind.VARIABLE_INITIALIZER) {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
            parameter<Boolean>("isMismatchDueToNullability")
        }

        val ASSIGNMENT_TYPE_MISMATCH by error<KtExpression>(PositioningStrategyKind.REFERENCE_OR_OPERATOR) {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
            parameter<Boolean>("isMismatchDueToNullability")
        }

        val CONDITION_TYPE_MISMATCH by error<PsiElement> {
            parameter<ConeKotlinType>("actualType")
            parameter<Boolean>("isMismatchDueToNullability")
        }
        val THROWABLE_TYPE_MISMATCH by error<PsiElement> {
            parameter<ConeKotlinType>("actualType")
            parameter<Boolean>("isMismatchDueToNullability")
        }

        val RESULT_TYPE_MISMATCH by error<KtExpression> {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
        }
        val COMPARE_TO_TYPE_MISMATCH by error<KtExpression>(PositioningStrategyKind.OPERATOR) {
            parameter<ConeKotlinType>("actualType")
        }
        val HAS_NEXT_FUNCTION_TYPE_MISMATCH by error<KtExpression> {
            parameter<ConeKotlinType>("actualType")
        }
        val COMPONENT_FUNCTION_RETURN_TYPE_MISMATCH by error<KtExpression> {
            parameter<Name>("componentFunctionName")
            parameter<ConeKotlinType>("destructingType")
            parameter<ConeKotlinType>("expectedType")
        }
        val DELEGATE_SPECIAL_FUNCTION_RETURN_TYPE_MISMATCH by error<KtExpression>(PositioningStrategyKind.PROPERTY_DELEGATE_BY_KEYWORD) {
            parameter<String>("delegateFunction")
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
        }
    }

    val AMBIGUITY by object : DiagnosticGroup("Ambiguity") {
        val OVERLOAD_RESOLUTION_AMBIGUITY by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Collection<Symbol>>("candidates")
        }

        val ASSIGN_OPERATOR_AMBIGUITY by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<Collection<Symbol>>("candidates")
        }
        val ITERATOR_AMBIGUITY by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }
        val HAS_NEXT_FUNCTION_AMBIGUITY by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }
        val NEXT_AMBIGUITY by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }
        val COMPONENT_FUNCTION_AMBIGUITY by error<PsiElement> {
            parameter<Name>("functionWithAmbiguityName")
            parameter<Collection<Symbol>>("candidates")
            parameter<ConeKotlinType>("destructingType")
        }
        val DELEGATE_SPECIAL_FUNCTION_AMBIGUITY by error<KtExpression>(PositioningStrategyKind.PROPERTY_DELEGATE_BY_KEYWORD) {
            parameter<String>("expectedFunctionSignature")
            parameter<Collection<FirBasedSymbol<*>>>("candidates")
        }

        val COMPILER_REQUIRED_ANNOTATION_AMBIGUITY by error<PsiElement> {
            parameter<ConeKotlinType>("typeFromCompilerPhase")
            parameter<ConeKotlinType>("typeFromTypesPhase")
        }
        val AMBIGUOUS_FUNCTION_TYPE_KIND by error<PsiElement> {
            parameter<Collection<FunctionTypeKind>>("kinds")
        }

        val CONTEXT_SENSITIVE_RESOLUTION_AMBIGUITY by error<KtElement> {
            parameter<FirBasedSymbol<*>>("resolvedCandidate")
            parameter<Collection<FirBasedSymbol<*>>>("contextSensitiveCandidates")
        }
    }

    val CONTEXT_PARAMETERS_RESOLUTION by object : DiagnosticGroup("Context parameters resolution") {
        val NO_CONTEXT_ARGUMENT by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirValueParameterSymbol>("symbol")
        }
        val AMBIGUOUS_CONTEXT_ARGUMENT by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirValueParameterSymbol>("symbol")
        }
        val CONTEXTUAL_OVERLOAD_SHADOWED by warning<KtElement>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS) {
            parameter<Collection<FirBasedSymbol<*>>>("symbols")
        }
        val MULTIPLE_CONTEXT_LISTS by error<KtElement>()
        val CONTEXT_PARAMETER_WITHOUT_NAME by error<KtParameter>()
        val CONTEXT_PARAMETERS_WITH_BACKING_FIELD by error<KtElement>(PositioningStrategyKind.CONTEXT_KEYWORD)
        val NAMED_CONTEXT_PARAMETER_IN_FUNCTION_TYPE by error<KtElement>()
        val CONTEXT_PARAMETER_WITH_DEFAULT by error<KtElement>()
        val UNSUPPORTED_CONTEXTUAL_DECLARATION_CALL by error<KtElement>(PositioningStrategyKind.NAME_IDENTIFIER)
        val AMBIGUOUS_CALL_WITH_IMPLICIT_CONTEXT_RECEIVER by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED)
        val COROUTINE_CONTEXT_AS_CONTEXT_PARAMETER_IS_RESERVED by error<KtElement>()
    }

    val TYPES_AND_TYPE_PARAMETERS by object : DiagnosticGroup("Types & type parameters") {
        val RECURSION_IN_IMPLICIT_TYPES by error<PsiElement>()
        val INFERENCE_ERROR by error<PsiElement>()
        val PROJECTION_ON_NON_CLASS_TYPE_ARGUMENT by error<PsiElement>()

        val UPPER_BOUND_VIOLATED by error<PsiElement>(init = upperBoundViolatedDiagnosticInit(withExtraMessage = true))
        val UPPER_BOUND_VIOLATED_DEPRECATION_WARNING by warning<PsiElement>(init = upperBoundViolatedDiagnosticInit(withExtraMessage = true))
        val UPPER_BOUND_VIOLATED_IN_TYPE_OPERATOR_OR_PARAMETER_BOUNDS by deprecationError<PsiElement>(
            LanguageFeature.ForbidUpperBoundsViolationOnTypeOperatorAndParameterBounds,
            init = upperBoundViolatedDiagnosticInit(withExtraMessage = true),
        )
        val UPPER_BOUND_VIOLATED_IN_TYPEALIAS_EXPANSION by error<PsiElement>(init = upperBoundViolatedDiagnosticInit())
        val UPPER_BOUND_VIOLATED_IN_TYPEALIAS_EXPANSION_DEPRECATION_WARNING by warning<PsiElement>(init = upperBoundViolatedDiagnosticInit())
        val UPPER_BOUND_VIOLATED_IN_LHS_OF_CLASS_LITERAL_WARNING by warning<PsiElement>(init = upperBoundViolatedDiagnosticInit())

        val TYPE_ARGUMENTS_NOT_ALLOWED by error<PsiElement> {
            parameter<String>("place")
        }
        val TYPE_ARGUMENTS_NOT_ALLOWED_WARNING by warning<PsiElement> {
            parameter<String>("place")
        }
        val TYPE_ARGUMENTS_NOT_ALLOWED_IN_PACKAGE_QUALIFIER_WARNING by warning<PsiElement>()
        val TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED by error<PsiElement>()
        val WRONG_NUMBER_OF_TYPE_ARGUMENTS by error<PsiElement>(PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_SELF) {
            parameter<Int>("expectedCount")
            parameter<FirBasedSymbol<*>>("owner")
        }
        val WRONG_NUMBER_OF_TYPE_ARGUMENTS_WARNING by warning<PsiElement>(PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_SELF) {
            parameter<Int>("expectedCount")
            parameter<FirBasedSymbol<*>>("owner")
            parameter<ConeKotlinType>("type")
        }
        val WRONG_NUMBER_OF_TYPE_ARGUMENTS_IN_LOCAL_CLASS_IN_LHS_WARNING by warning<PsiElement>(PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_SELF) {
            parameter<Int>("expectedCount")
            parameter<FirBasedSymbol<*>>("owner")
        }
        val WRONG_NUMBER_OF_TYPE_ARGUMENTS_IN_GET_CLASS_WARNING by warning<PsiElement>(PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_SELF) {
            parameter<Int>("expectedCount")
            parameter<FirBasedSymbol<*>>("owner")
        }
        val INVALID_QUALIFIER_IN_LHS_OF_CALLABLE_REFERENCE_TO_STATIC by deprecationError<PsiElement>(
            featureForError = LanguageFeature.ProhibitCallableReferencesToStaticsWithTypeArgumentsOrNullMarkInLhs
        ) {
            parameter<String>("kind")
        }
        val NO_TYPE_ARGUMENTS_ON_RHS by error<PsiElement> {
            parameter<Int>("expectedCount")
            parameter<FirClassLikeSymbol<*>>("classifier")
        }
        val OUTER_CLASS_ARGUMENTS_REQUIRED by error<PsiElement> {
            parameter<FirClassLikeSymbol<*>>("outer")
        }
        val TYPE_PARAMETERS_IN_OBJECT by error<PsiElement>(PositioningStrategyKind.TYPE_PARAMETERS_LIST)
        val TYPE_PARAMETERS_IN_ANONYMOUS_OBJECT by error<PsiElement>(PositioningStrategyKind.TYPE_PARAMETERS_LIST)
        val ILLEGAL_PROJECTION_USAGE by error<PsiElement>()
        val TYPE_PARAMETERS_IN_ENUM by error<PsiElement>()
        val CONFLICTING_PROJECTION by error<KtTypeProjection>(PositioningStrategyKind.VARIANCE_MODIFIER) {
            parameter<ConeKotlinType>("type")
        }
        val CONFLICTING_PROJECTION_IN_TYPEALIAS_EXPANSION by error<KtElement>(PositioningStrategyKind.VARIANCE_MODIFIER) {
            parameter<ConeKotlinType>("type")
        }
        val ILLEGAL_PROJECTION_IN_TYPEALIAS_EXPANSION by error<KtElement>()
        val CONFLICTING_PROJECTION_IN_CALLABLE_REFERENCE_WARNING by warning<KtTypeProjection>(PositioningStrategyKind.VARIANCE_MODIFIER) {
            parameter<ConeKotlinType>("type")
        }
        val REDUNDANT_PROJECTION by warning<KtTypeProjection>(PositioningStrategyKind.VARIANCE_MODIFIER) {
            parameter<ConeKotlinType>("type")
        }
        val VARIANCE_ON_TYPE_PARAMETER_NOT_ALLOWED by error<KtTypeParameter>(PositioningStrategyKind.VARIANCE_MODIFIER)

        val CATCH_PARAMETER_WITH_DEFAULT_VALUE by error<PsiElement>()
        val TYPE_PARAMETER_IN_CATCH_CLAUSE by error<PsiElement>()
        val GENERIC_THROWABLE_SUBCLASS by error<KtTypeParameter>()
        val INNER_CLASS_OF_GENERIC_THROWABLE_SUBCLASS by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME)

        val KCLASS_WITH_NULLABLE_TYPE_PARAMETER_IN_SIGNATURE by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }

        val TYPE_PARAMETER_AS_REIFIED by error<PsiElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }
        val TYPE_PARAMETER_AS_REIFIED_DEPRECATION_WARNING by warning<PsiElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }

        val TYPE_PARAMETER_AS_REIFIED_ARRAY_ERROR by error<PsiElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }

        val REIFIED_TYPE_FORBIDDEN_SUBSTITUTION by error<PsiElement> {
            parameter<ConeKotlinType>("type")
        }
        val DEFINITELY_NON_NULLABLE_AS_REIFIED by error<PsiElement>()
        val TYPE_INTERSECTION_AS_REIFIED by deprecationError<PsiElement>(LanguageFeature.ProhibitIntersectionReifiedTypeParameter) {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<Collection<ConeKotlinType>>("types")
        }
        val TYPE_INTERSECTION_AS_REIFIED_DEPRECATION_WARNING by warning<PsiElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<Collection<ConeKotlinType>>("types")
        }

        val FINAL_UPPER_BOUND by warning<KtElement> {
            parameter<ConeKotlinType>("type")
        }

        val UPPER_BOUND_IS_EXTENSION_OR_CONTEXT_FUNCTION_TYPE by error<KtElement>()

        val BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER by error<KtElement>()

        val ONLY_ONE_CLASS_BOUND_ALLOWED by error<KtElement>()

        val REPEATED_BOUND by error<KtElement>()

        val CONFLICTING_UPPER_BOUNDS by error<KtNamedDeclaration> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }

        val NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER by error<KtSimpleNameExpression> {
            parameter<Name>("typeParameterName")
            parameter<Symbol>("typeParametersOwner")
        }

        val BOUND_ON_TYPE_ALIAS_PARAMETER_NOT_ALLOWED by error<KtElement>()

        val REIFIED_TYPE_PARAMETER_NO_INLINE by error<KtTypeParameter>(PositioningStrategyKind.REIFIED_MODIFIER)

        val REIFIED_TYPE_PARAMETER_ON_ALIAS by deprecationError<KtTypeParameter>(
            LanguageFeature.ForbidReifiedTypeParametersOnTypeAliases, PositioningStrategyKind.REIFIED_MODIFIER
        )

        val TYPE_PARAMETERS_NOT_ALLOWED by error<KtDeclaration>(PositioningStrategyKind.TYPE_PARAMETERS_LIST)

        val INCORRECT_TYPE_PARAMETER_OF_PROPERTY by error<KtTypeParameter>()

        val IMPLICIT_NOTHING_RETURN_TYPE by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER)
        val IMPLICIT_NOTHING_PROPERTY_TYPE by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER)

        val ABBREVIATED_NOTHING_RETURN_TYPE by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER) {
            isSuppressible = true
        }
        val ABBREVIATED_NOTHING_PROPERTY_TYPE by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER) {
            isSuppressible = true
        }

        val CYCLIC_GENERIC_UPPER_BOUND by error<PsiElement> {
            parameter<List<FirTypeParameterSymbol>>("typeParameters")
        }

        val FINITE_BOUNDS_VIOLATION by error<PsiElement>()
        val FINITE_BOUNDS_VIOLATION_IN_JAVA by warning<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<List<Symbol>>("containingTypes")
        }
        val EXPANSIVE_INHERITANCE by error<PsiElement>()
        val EXPANSIVE_INHERITANCE_IN_JAVA by warning<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<List<Symbol>>("containingTypes")
        }

        val DEPRECATED_TYPE_PARAMETER_SYNTAX by error<KtDeclaration>(PositioningStrategyKind.TYPE_PARAMETERS_LIST)

        val MISPLACED_TYPE_PARAMETER_CONSTRAINTS by warning<KtTypeParameter>()

        val DYNAMIC_SUPERTYPE by error<KtElement>()

        val DYNAMIC_UPPER_BOUND by error<KtElement>()

        val DYNAMIC_RECEIVER_NOT_ALLOWED by error<KtElement>()

        val DYNAMIC_RECEIVER_EXPECTED_BUT_WAS_NON_DYNAMIC by error<PsiElement> {
            parameter<ConeKotlinType>("actualType")
        }

        val INCOMPATIBLE_TYPES by error<KtElement> {
            parameter<ConeKotlinType>("typeA")
            parameter<ConeKotlinType>("typeB")
        }

        val INCOMPATIBLE_TYPES_WARNING by warning<KtElement> {
            parameter<ConeKotlinType>("typeA")
            parameter<ConeKotlinType>("typeB")
        }

        val TYPE_VARIANCE_CONFLICT_ERROR by error<PsiElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<Variance>("typeParameterVariance")
            parameter<Variance>("variance")
            parameter<ConeKotlinType>("containingType")
        }

        val TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE by error<PsiElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<Variance>("typeParameterVariance")
            parameter<Variance>("variance")
            parameter<ConeKotlinType>("containingType")
        }

        val SMARTCAST_IMPOSSIBLE by error<KtExpression> {
            parameter<ConeKotlinType>("desiredType")
            parameter<FirExpression>("subject")
            parameter<String>("description")
            parameter<Boolean>("isCastToNotNull")
        }

        val SMARTCAST_IMPOSSIBLE_ON_IMPLICIT_INVOKE_RECEIVER by error<KtExpression> {
            parameter<ConeKotlinType>("desiredType")
            parameter<FirExpression>("subject")
            parameter<String>("description")
            parameter<Boolean>("isCastToNotNull")
        }

        val DEPRECATED_SMARTCAST_ON_DELEGATED_PROPERTY by warning<KtExpression> {
            parameter<ConeKotlinType>("desiredType")
            parameter<FirCallableSymbol<*>>("property")
        }

        val PLATFORM_CLASS_MAPPED_TO_KOTLIN by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ClassId>("kotlinClass")
        }

        val INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION by deprecationError<PsiElement>(
            LanguageFeature.ForbidInferringTypeVariablesIntoEmptyIntersection
        ) {
            parameter<String>("typeVariableDescription")
            parameter<Collection<ConeKotlinType>>("incompatibleTypes")
            parameter<String>("description")
            parameter<String>("causingTypes")
        }

        val INFERRED_TYPE_VARIABLE_INTO_POSSIBLE_EMPTY_INTERSECTION by warning<PsiElement> {
            parameter<String>("typeVariableDescription")
            parameter<Collection<ConeKotlinType>>("incompatibleTypes")
            parameter<String>("description")
            parameter<String>("causingTypes")
        }

        val INCORRECT_LEFT_COMPONENT_OF_INTERSECTION by error<KtElement>()
        val INCORRECT_RIGHT_COMPONENT_OF_INTERSECTION by error<KtElement>()

        val NULLABLE_ON_DEFINITELY_NOT_NULLABLE by error<KtElement>()
        val REDUNDANT_NULLABLE by warning<KtElement>(PositioningStrategyKind.REDUNDANT_NULLABLE)

        val INFERRED_INVISIBLE_REIFIED_TYPE_ARGUMENT_WARNING by warning<KtElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<ConeKotlinType>("typeArgumentType")
        }
        val INFERRED_INVISIBLE_VARARG_TYPE_ARGUMENT_WARNING by warning<KtElement> {
            parameter<FirTypeParameterSymbol>("typeParameter")
            parameter<ConeKotlinType>("typeArgumentType")
            parameter<FirValueParameterSymbol>("valueParameter")
        }
        val INFERRED_INVISIBLE_RETURN_TYPE_WARNING by warning<KtElement> {
            parameter<FirBasedSymbol<*>>("calleeSymbol")
            parameter<ConeKotlinType>("returnType")
        }
        val GENERIC_QUALIFIER_ON_CONSTRUCTOR_CALL by deprecationError<PsiElement>(
            LanguageFeature.ProhibitGenericQualifiersOnConstructorCalls,
            PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_SELF
        )
        val ATOMIC_REF_WITHOUT_CONSISTENT_IDENTITY by warning<PsiElement> {
            parameter<ClassId>("atomicRef")
            parameter<ConeKotlinType>("argumentType")
            parameter<ClassId?>("suggestedType")
        }
    }

    val REFLECTION by object : DiagnosticGroup("Reflection") {
        val EXTENSION_IN_CLASS_REFERENCE_NOT_ALLOWED by error<KtExpression>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirCallableSymbol<*>>("referencedDeclaration")
        }
        val CALLABLE_REFERENCE_LHS_NOT_A_CLASS by error<KtExpression>()
        val CALLABLE_REFERENCE_TO_ANNOTATION_CONSTRUCTOR by error<KtExpression>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED)
        val ADAPTED_CALLABLE_REFERENCE_AGAINST_REFLECTION_TYPE by error<KtExpression>()

        val CLASS_LITERAL_LHS_NOT_A_CLASS by error<KtExpression>()
        val CLASS_LITERAL_LHS_NOT_A_CLASS_WARNING by warning<KtExpression>()
        val NULLABLE_TYPE_IN_CLASS_LITERAL_LHS by error<KtExpression>()
        val EXPRESSION_OF_NULLABLE_TYPE_IN_CLASS_LITERAL_LHS by error<PsiElement> {
            parameter<ConeKotlinType>("lhsType")
        }
        val EXPRESSION_OF_NULLABLE_TYPE_IN_CLASS_LITERAL_LHS_WARNING by warning<PsiElement> {
            parameter<ConeKotlinType>("lhsType")
        }
        val UNSUPPORTED_CLASS_LITERALS_WITH_EMPTY_LHS by error<KtElement>()
        val UNSUPPORTED_ARRAY_OF_NOTHING_IN_CLASS_LITERAL_LHS by warning<PsiElement> {
            parameter<String>("unsupported")
        }
        val MUTABLE_PROPERTY_WITH_CAPTURED_TYPE by warning<PsiElement>()
    }

    val OVERRIDES by object : DiagnosticGroup("overrides") {
        val NOTHING_TO_OVERRIDE by error<KtModifierListOwner>(PositioningStrategyKind.OVERRIDE_MODIFIER) {
            parameter<FirCallableSymbol<*>>("declaration")
            parameter<List<FirCallableSymbol<*>>>("candidates")
        }

        val CANNOT_OVERRIDE_INVISIBLE_MEMBER by error<KtNamedDeclaration>(PositioningStrategyKind.OVERRIDE_MODIFIER) {
            parameter<FirCallableSymbol<*>>("overridingMember")
            parameter<FirCallableSymbol<*>>("baseMember")
        }

        val DATA_CLASS_OVERRIDE_CONFLICT by error<KtClassOrObject>(PositioningStrategyKind.DATA_MODIFIER) {
            parameter<FirCallableSymbol<*>>("overridingMember")
            parameter<FirCallableSymbol<*>>("baseMember")
        }

        val DATA_CLASS_OVERRIDE_DEFAULT_VALUES by error<KtElement>(PositioningStrategyKind.DATA_MODIFIER) {
            parameter<FirCallableSymbol<*>>("overridingMember")
            parameter<FirClassSymbol<*>>("baseType")
        }

        val CANNOT_WEAKEN_ACCESS_PRIVILEGE by error<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER) {
            parameter<Visibility>("overridingVisibility")
            parameter<FirCallableSymbol<*>>("overridden")
            parameter<Name>("containingClassName")
        }
        val CANNOT_WEAKEN_ACCESS_PRIVILEGE_WARNING by warning<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER) {
            parameter<Visibility>("overridingVisibility")
            parameter<FirCallableSymbol<*>>("overridden")
            parameter<Name>("containingClassName")
        }
        val CANNOT_CHANGE_ACCESS_PRIVILEGE by error<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER) {
            parameter<Visibility>("overridingVisibility")
            parameter<FirCallableSymbol<*>>("overridden")
            parameter<Name>("containingClassName")
        }
        val CANNOT_CHANGE_ACCESS_PRIVILEGE_WARNING by warning<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER) {
            parameter<Visibility>("overridingVisibility")
            parameter<FirCallableSymbol<*>>("overridden")
            parameter<Name>("containingClassName")
        }
        val CANNOT_INFER_VISIBILITY by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("callable")
        }
        val CANNOT_INFER_VISIBILITY_WARNING by warning<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("callable")
        }

        val MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<Name>("name")
            parameter<FirValueParameterSymbol>("valueParameter")
            parameter<List<FirCallableSymbol<*>>>("baseFunctions")
        }
        val MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_WHEN_NO_EXPLICIT_OVERRIDE by error<KtElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<Name>("name")
            parameter<FirValueParameterSymbol>("valueParameter")
            parameter<List<FirCallableSymbol<*>>>("baseFunctions")
        }
        val MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_DEPRECATION by deprecationError<KtElement>(
            LanguageFeature.ProhibitAllMultipleDefaultsInheritedFromSupertypes,
            PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT
        ) {
            parameter<Name>("name")
            parameter<FirValueParameterSymbol>("valueParameter")
            parameter<List<FirCallableSymbol<*>>>("baseFunctions")
        }
        val MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_WHEN_NO_EXPLICIT_OVERRIDE_DEPRECATION by deprecationError<KtElement>(
            LanguageFeature.ProhibitAllMultipleDefaultsInheritedFromSupertypes,
            PositioningStrategyKind.DECLARATION_NAME
        ) {
            parameter<Name>("name")
            parameter<FirValueParameterSymbol>("valueParameter")
            parameter<List<FirCallableSymbol<*>>>("baseFunctions")
        }

        val TYPEALIAS_EXPANDS_TO_ARRAY_OF_NOTHINGS by error<KtElement> {
            parameter<ConeKotlinType>("type")
        }

        val OVERRIDING_FINAL_MEMBER by error<KtNamedDeclaration>(PositioningStrategyKind.OVERRIDE_MODIFIER) {
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
            parameter<Name>("containingClassName")
        }

        val RETURN_TYPE_MISMATCH_ON_OVERRIDE by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_RETURN_TYPE) {
            parameter<FirCallableSymbol<*>>("function")
            parameter<FirCallableSymbol<*>>("superFunction")
        }
        val PROPERTY_TYPE_MISMATCH_ON_OVERRIDE by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_RETURN_TYPE) {
            parameter<FirCallableSymbol<*>>("property")
            parameter<FirCallableSymbol<*>>("superProperty")
        }
        val VAR_TYPE_MISMATCH_ON_OVERRIDE by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_RETURN_TYPE) {
            parameter<FirCallableSymbol<*>>("variable")
            parameter<FirCallableSymbol<*>>("superVariable")
        }

        val RETURN_TYPE_MISMATCH_ON_INHERITANCE by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("conflictingDeclaration1")
            parameter<FirCallableSymbol<*>>("conflictingDeclaration2")
        }
        val PROPERTY_TYPE_MISMATCH_ON_INHERITANCE by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("conflictingDeclaration1")
            parameter<FirCallableSymbol<*>>("conflictingDeclaration2")
        }
        val VAR_TYPE_MISMATCH_ON_INHERITANCE by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("conflictingDeclaration1")
            parameter<FirCallableSymbol<*>>("conflictingDeclaration2")
        }

        val RETURN_TYPE_MISMATCH_BY_DELEGATION by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("delegateDeclaration")
            parameter<FirCallableSymbol<*>>("baseDeclaration")
        }
        val PROPERTY_TYPE_MISMATCH_BY_DELEGATION by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("delegateDeclaration")
            parameter<FirCallableSymbol<*>>("baseDeclaration")
        }

        val VAR_OVERRIDDEN_BY_VAL_BY_DELEGATION by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("delegateDeclaration")
            parameter<FirCallableSymbol<*>>("baseDeclaration")
        }

        val CONFLICTING_INHERITED_MEMBERS by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirClassSymbol<*>>("owner")
            parameter<List<FirCallableSymbol<*>>>("conflictingDeclarations")
        }

        val ABSTRACT_MEMBER_NOT_IMPLEMENTED by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<List<FirCallableSymbol<*>>>("missingDeclarations")
        }
        val ABSTRACT_MEMBER_INCORRECTLY_DELEGATED by deprecationError<KtClassOrObject>(
            LanguageFeature.ForbidObjectDelegationToItself,
            PositioningStrategyKind.DECLARATION_NAME
        ) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<List<FirCallableSymbol<*>>>("missingDeclarations")
        }
        val ABSTRACT_MEMBER_NOT_IMPLEMENTED_BY_ENUM_ENTRY by error<KtEnumEntry>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirEnumEntrySymbol>("enumEntry")
            parameter<List<FirCallableSymbol<*>>>("missingDeclarations")
        }
        val ABSTRACT_CLASS_MEMBER_NOT_IMPLEMENTED by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<List<FirCallableSymbol<*>>>("missingDeclarations")
        }
        val INVISIBLE_ABSTRACT_MEMBER_FROM_SUPER_ERROR by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<List<FirCallableSymbol<*>>>("invisibleDeclarations")
        }
        val AMBIGUOUS_ANONYMOUS_TYPE_INFERRED by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<Collection<ConeKotlinType>>("superTypes")
        }
        val MANY_IMPL_MEMBER_NOT_IMPLEMENTED by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<FirCallableSymbol<*>>("missingDeclaration")
        }
        val MANY_INTERFACES_MEMBER_NOT_IMPLEMENTED by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<FirCallableSymbol<*>>("missingDeclaration")
        }
        val OVERRIDING_FINAL_MEMBER_BY_DELEGATION by error<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("delegatedDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }
        val DELEGATED_MEMBER_HIDES_SUPERTYPE_OVERRIDE by warning<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("delegatedDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }

        val VAR_OVERRIDDEN_BY_VAL by error<KtNamedDeclaration>(PositioningStrategyKind.VAL_OR_VAR_NODE) {
            parameter<FirCallableSymbol<*>>("overridingDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }
        val VAR_IMPLEMENTED_BY_INHERITED_VAL by deprecationError<KtNamedDeclaration>(
            LanguageFeature.ProhibitImplementingVarByInheritedVal,
            PositioningStrategyKind.DECLARATION_NAME,
        ) {
            parameter<FirClassSymbol<*>>("classOrObject")
            parameter<FirCallableSymbol<*>>("overridingDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }
        val LATEINIT_VAL_OVERRIDDEN_BY_VAL by error<KtNamedDeclaration>(PositioningStrategyKind.VAL_OR_VAR_NODE) {
            parameter<FirCallableSymbol<*>>("overridingDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }
        val NON_FINAL_MEMBER_IN_FINAL_CLASS by warning<KtNamedDeclaration>(PositioningStrategyKind.OPEN_MODIFIER)
        val NON_FINAL_MEMBER_IN_OBJECT by warning<KtNamedDeclaration>(PositioningStrategyKind.OPEN_MODIFIER)
        val VIRTUAL_MEMBER_HIDDEN by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("declared")
            parameter<FirRegularClassSymbol>("overriddenContainer")
        }
        val PARAMETER_NAME_CHANGED_ON_OVERRIDE by warning<KtParameter>(PositioningStrategyKind.NAME_IDENTIFIER) {
            parameter<FirRegularClassSymbol>("superType")
            parameter<FirValueParameterSymbol>("conflictingParameter")
        }
        val DIFFERENT_NAMES_FOR_THE_SAME_PARAMETER_IN_SUPERTYPES by warning<KtClassOrObject>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirValueParameterSymbol>("currentParameter")
            parameter<FirValueParameterSymbol>("conflictingParameter")
            parameter<Int>("parameterNumber")
            parameter<List<FirNamedFunctionSymbol>>("conflictingFunctions")
        }
        val SUSPEND_OVERRIDDEN_BY_NON_SUSPEND by error<KtCallableDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("overridingDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }
        val NON_SUSPEND_OVERRIDDEN_BY_SUSPEND by error<KtCallableDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("overridingDeclaration")
            parameter<FirCallableSymbol<*>>("overriddenDeclaration")
        }

        val OVERRIDING_IGNORABLE_WITH_MUST_USE by warning<KtDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("method")
            parameter<FirClassLikeSymbol<*>>("parentClass")
        }
    }

    val REDECLARATIONS by object : DiagnosticGroup("Redeclarations") {
        val MANY_COMPANION_OBJECTS by error<KtObjectDeclaration>(PositioningStrategyKind.COMPANION_OBJECT)
        val CONFLICTING_OVERLOADS by error<PsiElement>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS) {
            parameter<Collection<Symbol>>("conflictingOverloads")
        }
        val REDECLARATION by error<KtNamedDeclaration>(PositioningStrategyKind.NAME_IDENTIFIER) {
            parameter<Collection<Symbol>>("conflictingDeclarations")
        }
        val CLASSIFIER_REDECLARATION by error<KtNamedDeclaration>(PositioningStrategyKind.ACTUAL_DECLARATION_NAME) {
            parameter<Collection<Symbol>>("conflictingDeclarations")
        }
        val COMPILER_PLUGIN_REDECLARATION by error<KtNamedDeclaration>(PositioningStrategyKind.ACTUAL_DECLARATION_NAME) {
            parameter<Collection<Symbol>>("conflictingDeclarations")
        }
        val PACKAGE_CONFLICTS_WITH_CLASSIFIER by error<KtPackageDirective>(PositioningStrategyKind.PACKAGE_DIRECTIVE_NAME_EXPRESSION) {
            parameter<ClassId>("conflictingClassId")
        }
        val EXPECT_AND_ACTUAL_IN_THE_SAME_MODULE by error<KtNamedDeclaration>(PositioningStrategyKind.ACTUAL_DECLARATION_NAME) {
            parameter<Symbol>("declaration")
        }
        val METHOD_OF_ANY_IMPLEMENTED_IN_INTERFACE by error<PsiElement>(PositioningStrategyKind.DECLARATION_NAME)
        val EXTENSION_SHADOWED_BY_MEMBER by warning<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("member")
        }
        val EXTENSION_FUNCTION_SHADOWED_BY_MEMBER_PROPERTY_WITH_INVOKE by warning<PsiElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirCallableSymbol<*>>("member")
            parameter<FirCallableSymbol<*>>("invokeOperator")
        }
    }

    val INVALID_LOCAL_DECLARATIONS by object : DiagnosticGroup("Invalid local declarations") {
        val LOCAL_OBJECT_NOT_ALLOWED by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<Name>("objectName")
        }
        val LOCAL_INTERFACE_NOT_ALLOWED by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<Name>("interfaceName")
        }
    }

    val FUNCTIONS by object : DiagnosticGroup("Functions") {
        val ABSTRACT_FUNCTION_IN_NON_ABSTRACT_CLASS by error<KtFunction>(PositioningStrategyKind.MODALITY_MODIFIER) {
            parameter<FirCallableSymbol<*>>("function")
            parameter<FirClassSymbol<*>>("containingClass")
        }
        val ABSTRACT_FUNCTION_WITH_BODY by error<KtFunction>(PositioningStrategyKind.MODALITY_MODIFIER) {
            parameter<FirCallableSymbol<*>>("function")
        }
        val NON_ABSTRACT_FUNCTION_WITH_NO_BODY by error<KtFunction>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS) {
            parameter<FirCallableSymbol<*>>("function")
        }
        val PRIVATE_FUNCTION_WITH_NO_BODY by error<KtFunction>(PositioningStrategyKind.VISIBILITY_MODIFIER) {
            parameter<FirCallableSymbol<*>>("function")
        }

        val NON_MEMBER_FUNCTION_NO_BODY by error<KtFunction>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS) {
            parameter<FirCallableSymbol<*>>("function")
        }

        val FUNCTION_DECLARATION_WITH_NO_NAME by error<KtFunction>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val ANONYMOUS_FUNCTION_WITH_NAME by error<KtFunction>(PositioningStrategyKind.DECLARATION_NAME)
        val SINGLE_ANONYMOUS_FUNCTION_WITH_NAME by deprecationError<KtFunction>(
            LanguageFeature.ProhibitSingleNamedFunctionAsExpression,
            PositioningStrategyKind.DECLARATION_NAME
        )

        val ANONYMOUS_FUNCTION_PARAMETER_WITH_DEFAULT_VALUE by error<KtParameter>(PositioningStrategyKind.PARAMETER_DEFAULT_VALUE)
        val USELESS_VARARG_ON_PARAMETER by warning<KtParameter>()
        val MULTIPLE_VARARG_PARAMETERS by error<KtParameter>(PositioningStrategyKind.PARAMETER_VARARG_MODIFIER)
        val FORBIDDEN_VARARG_PARAMETER_TYPE by error<KtParameter>(PositioningStrategyKind.PARAMETER_VARARG_MODIFIER) {
            parameter<ConeKotlinType>("varargParameterType")
        }
        val VALUE_PARAMETER_WITHOUT_EXPLICIT_TYPE by error<KtParameter>()

        val CANNOT_INFER_PARAMETER_TYPE by error<KtElement> {
            parameter<FirTypeParameterSymbol>("parameter")
        }
        val CANNOT_INFER_VALUE_PARAMETER_TYPE by error<KtElement> {
            parameter<FirValueParameterSymbol>("parameter")
        }
        val CANNOT_INFER_IT_PARAMETER_TYPE by error<KtElement>()
        val CANNOT_INFER_RECEIVER_PARAMETER_TYPE by error<KtElement>()

        val NO_TAIL_CALLS_FOUND by warning<KtNamedFunction>(PositioningStrategyKind.TAILREC_MODIFIER)
        val TAILREC_ON_VIRTUAL_MEMBER_ERROR by error<KtNamedFunction>(PositioningStrategyKind.TAILREC_MODIFIER)
        val NON_TAIL_RECURSIVE_CALL by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val TAIL_RECURSION_IN_TRY_IS_NOT_SUPPORTED by warning<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val DATA_OBJECT_CUSTOM_EQUALS_OR_HASH_CODE by error<KtNamedFunction>(PositioningStrategyKind.OVERRIDE_MODIFIER)
    }

    val PARAMETER_DEFAULT_VALUES by object : DiagnosticGroup("Parameter default values") {
        val DEFAULT_VALUE_NOT_ALLOWED_IN_OVERRIDE by error<KtElement>()
    }

    val FUN_INTERFACES by object : DiagnosticGroup("Fun interfaces") {
        val FUN_INTERFACE_WRONG_COUNT_OF_ABSTRACT_MEMBERS by error<KtClass>(PositioningStrategyKind.FUN_MODIFIER)
        val FUN_INTERFACE_CANNOT_HAVE_ABSTRACT_PROPERTIES by error<KtDeclaration>(PositioningStrategyKind.FUN_INTERFACE)
        val FUN_INTERFACE_ABSTRACT_METHOD_WITH_TYPE_PARAMETERS by error<KtDeclaration>(PositioningStrategyKind.FUN_INTERFACE)
        val FUN_INTERFACE_ABSTRACT_METHOD_WITH_DEFAULT_VALUE by error<KtDeclaration>(PositioningStrategyKind.FUN_INTERFACE)
        val FUN_INTERFACE_WITH_SUSPEND_FUNCTION by error<KtDeclaration>(PositioningStrategyKind.FUN_INTERFACE)
    }

    val PROPERTIES_AND_ACCESSORS by object : DiagnosticGroup("Properties & accessors") {
        val ABSTRACT_PROPERTY_IN_NON_ABSTRACT_CLASS by error<KtModifierListOwner>(PositioningStrategyKind.MODALITY_MODIFIER) {
            parameter<FirCallableSymbol<*>>("property")
            parameter<FirClassSymbol<*>>("containingClass")
        }
        val PRIVATE_PROPERTY_IN_INTERFACE by error<KtProperty>(PositioningStrategyKind.VISIBILITY_MODIFIER)

        val ABSTRACT_PROPERTY_WITH_INITIALIZER by error<KtExpression>()
        val PROPERTY_INITIALIZER_IN_INTERFACE by error<KtExpression>()
        val PROPERTY_WITH_NO_TYPE_NO_INITIALIZER by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val ABSTRACT_PROPERTY_WITHOUT_TYPE by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val LATEINIT_PROPERTY_WITHOUT_TYPE by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)

        val MUST_BE_INITIALIZED by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val MUST_BE_INITIALIZED_WARNING by warning<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val MUST_BE_INITIALIZED_OR_BE_FINAL by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val MUST_BE_INITIALIZED_OR_BE_FINAL_WARNING by warning<KtProperty>(
            PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS
        )
        val MUST_BE_INITIALIZED_OR_BE_ABSTRACT by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val MUST_BE_INITIALIZED_OR_BE_ABSTRACT_WARNING by warning<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val MUST_BE_INITIALIZED_OR_FINAL_OR_ABSTRACT by error<KtProperty>(
            PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS
        )
        val MUST_BE_INITIALIZED_OR_FINAL_OR_ABSTRACT_WARNING by warning<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val EXPLICIT_FIELD_MUST_BE_INITIALIZED by error<KtBackingField>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)

        val EXTENSION_PROPERTY_MUST_HAVE_ACCESSORS_OR_BE_ABSTRACT by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val UNNECESSARY_LATEINIT by warning<KtProperty>(PositioningStrategyKind.LATEINIT_MODIFIER)

        val BACKING_FIELD_IN_INTERFACE by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val EXTENSION_PROPERTY_WITH_BACKING_FIELD by error<KtExpression>()
        val PROPERTY_INITIALIZER_NO_BACKING_FIELD by error<KtExpression>()

        val ABSTRACT_DELEGATED_PROPERTY by error<KtExpression>()
        val DELEGATED_PROPERTY_IN_INTERFACE by error<KtExpression>()
        // TODO: val ACCESSOR_FOR_DELEGATED_PROPERTY by error1<PsiElement, FirPropertyAccessorSymbol>()

        val ABSTRACT_PROPERTY_WITH_GETTER by error<KtPropertyAccessor>()
        val ABSTRACT_PROPERTY_WITH_SETTER by error<KtPropertyAccessor>()
        val PRIVATE_SETTER_FOR_ABSTRACT_PROPERTY by error<KtModifierListOwner>(PositioningStrategyKind.PRIVATE_MODIFIER)
        val PRIVATE_SETTER_FOR_OPEN_PROPERTY by error<KtModifierListOwner>(PositioningStrategyKind.PRIVATE_MODIFIER)
        val VAL_WITH_SETTER by error<KtPropertyAccessor>()
        val CONST_VAL_NOT_TOP_LEVEL_OR_OBJECT by error<KtElement>(PositioningStrategyKind.CONST_MODIFIER)
        val CONST_VAL_WITH_GETTER by error<KtElement>()
        val CONST_VAL_WITH_DELEGATE by error<KtExpression>()
        val TYPE_CANT_BE_USED_FOR_CONST_VAL by error<KtProperty>(PositioningStrategyKind.CONST_MODIFIER) {
            parameter<ConeKotlinType>("constValType")
        }
        val CONST_VAL_WITHOUT_INITIALIZER by error<KtProperty>(PositioningStrategyKind.CONST_MODIFIER)
        val CONST_VAL_WITH_EBF by error<KtProperty>(PositioningStrategyKind.CONST_MODIFIER)
        val CONST_VAL_WITH_NON_CONST_INITIALIZER by error<KtExpression>()
        val CONST_VAL_WITH_CONTROL_FLOW_IN_INITIALIZER by error<KtExpression>()
        val DELEGATE_USES_EXTENSION_PROPERTY_TYPE_PARAMETER_ERROR by error<KtProperty>(PositioningStrategyKind.PROPERTY_DELEGATE) {
            parameter<FirTypeParameterSymbol>("usedTypeParameter")
        }
        val GETTER_VISIBILITY_DIFFERS_FROM_PROPERTY_VISIBILITY by error<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER)
        val SETTER_VISIBILITY_INCONSISTENT_WITH_PROPERTY_VISIBILITY by error<KtModifierListOwner>(
            PositioningStrategyKind.VISIBILITY_MODIFIER
        )
        val WRONG_GETTER_RETURN_TYPE by error<KtElement> {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
        }
        val WRONG_SETTER_RETURN_TYPE by error<KtElement>()
        val WRONG_SETTER_PARAMETER_TYPE by error<KtElement> {
            parameter<ConeKotlinType>("expectedType")
            parameter<ConeKotlinType>("actualType")
        }
        val ACCESSOR_FOR_DELEGATED_PROPERTY by error<KtPropertyAccessor>()
        val PROPERTY_INITIALIZER_WITH_EXPLICIT_FIELD_DECLARATION by error<KtExpression>()
        val PROPERTY_FIELD_DECLARATION_MISSING_INITIALIZER by error<KtBackingField>()
        val LATEINIT_NULLABLE_BACKING_FIELD by error<KtBackingField>(PositioningStrategyKind.LATEINIT_MODIFIER)
        val BACKING_FIELD_FOR_DELEGATED_PROPERTY by error<KtBackingField>(PositioningStrategyKind.FIELD_KEYWORD)
        val VAR_PROPERTY_WITH_EXPLICIT_BACKING_FIELD by error<PsiElement>(PositioningStrategyKind.VAL_OR_VAR_NODE)
        val NON_FINAL_PROPERTY_WITH_EXPLICIT_BACKING_FIELD by error<KtBackingField>()
        val EXPECT_PROPERTY_WITH_EXPLICIT_BACKING_FIELD by error<KtElement>(PositioningStrategyKind.EXPECT_ACTUAL_MODIFIER)
        val INCONSISTENT_BACKING_FIELD_TYPE by error<KtProperty>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val EXPLICIT_FIELD_VISIBILITY_MUST_BE_LESS_PERMISSIVE by error<KtProperty>(PositioningStrategyKind.VISIBILITY_MODIFIER)
        val PROPERTY_WITH_EXPLICIT_FIELD_AND_ACCESSORS by error<PsiElement>(
            PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS
        )
        val EXPLICIT_BACKING_FIELD_IN_INTERFACE by error<KtBackingField>(PositioningStrategyKind.FIELD_KEYWORD)
        val EXPLICIT_BACKING_FIELD_IN_ABSTRACT_PROPERTY by error<KtBackingField>(PositioningStrategyKind.FIELD_KEYWORD)
        val EXPLICIT_BACKING_FIELD_IN_EXTENSION by error<KtBackingField>(PositioningStrategyKind.FIELD_KEYWORD)
        val REDUNDANT_EXPLICIT_BACKING_FIELD by warning<KtBackingField>(PositioningStrategyKind.FIELD_KEYWORD)
        val ABSTRACT_PROPERTY_IN_PRIMARY_CONSTRUCTOR_PARAMETERS by error<KtModifierListOwner>(PositioningStrategyKind.ABSTRACT_MODIFIER)
        val LOCAL_VARIABLE_WITH_TYPE_PARAMETERS_WARNING by warning<KtProperty>(PositioningStrategyKind.TYPE_PARAMETERS_LIST)
        val LOCAL_VARIABLE_WITH_TYPE_PARAMETERS by error<KtProperty>(PositioningStrategyKind.TYPE_PARAMETERS_LIST)
        val EXPLICIT_TYPE_ARGUMENTS_IN_PROPERTY_ACCESS by error<KtExpression>(
            PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_WITHOUT_RECEIVER
        ) {
            parameter<String>("kind")
        }
        val EXPLICIT_TYPE_ARGUMENTS_IN_PROPERTY_ACCESS_WARNING by warning<KtExpression>(PositioningStrategyKind.TYPE_ARGUMENT_LIST_OR_WITHOUT_RECEIVER) {
            parameter<String>("kind")
        }
        val SAFE_CALLABLE_REFERENCE_CALL by error<KtExpression>()

        val LATEINIT_INTRINSIC_CALL_ON_NON_LITERAL by error<PsiElement>()
        val LATEINIT_INTRINSIC_CALL_ON_NON_LATEINIT by error<PsiElement>()
        val LATEINIT_INTRINSIC_CALL_ON_LATEINIT_VAL by error<PsiElement>()
        val LATEINIT_INTRINSIC_CALL_IN_INLINE_FUNCTION by error<PsiElement>()
        val LATEINIT_INTRINSIC_CALL_ON_NON_ACCESSIBLE_PROPERTY by error<PsiElement> {
            parameter<Symbol>("declaration")
        }

        val VOLATILE_INTRINSIC_CALL_ON_NON_LITERAL by error<PsiElement>()
        val VOLATILE_INTRINSIC_CALL_ON_NON_VOLATILE by error<PsiElement> {
            parameter<Symbol>("declaration")
        }
        val VOLATILE_INTRINSIC_CALL_ON_PROPERTY_WITH_CUSTOM_ACCESSORS by error<PsiElement> {
            parameter<Symbol>("declaration")
        }
        val VOLATILE_INTRINSIC_CALL_IN_INLINE_FUNCTION by error<PsiElement>()
        val VOLATILE_INTRINSIC_CALL_ON_NON_ACCESSIBLE_PROPERTY by error<PsiElement> {
            parameter<Symbol>("declaration")
        }
        val VOLATILE_INTRINSIC_CALL_ON_UNSUPPORTED_TYPE by error<PsiElement> {
            parameter<ConeKotlinType>("type")
        }
        val VOLATILE_INTRINSIC_CALL_ON_STATIC_PROPERTY by error<PsiElement> {
            parameter<Symbol>("declaration")
        }

        val LOCAL_EXTENSION_PROPERTY by error<PsiElement>()

        val UNNAMED_VAR_PROPERTY by error<PsiElement>(PositioningStrategyKind.VAL_OR_VAR_NODE)
        val UNNAMED_DELEGATED_PROPERTY by error<PsiElement>(PositioningStrategyKind.PROPERTY_DELEGATE_BY_KEYWORD)
        val UNNAMED_PROPERTY_WITH_IMPLICIT_IGNORABLE_TYPE by warning<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER) {
            parameter<ConeKotlinType>("ignorableType")
        }

        val DESTRUCTURING_SHORT_FORM_NAME_MISMATCH by warning<KtElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<Name>("destructuredName")
            parameter<Name>("propertyName")
        }
        val DESTRUCTURING_SHORT_FORM_OF_NON_DATA_CLASS by warning<KtElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<ConeKotlinType>("rhsType")
            parameter<Name>("destructuredName")
            parameter<String>("target")
        }
        val DESTRUCTURING_SHORT_FORM_UNDERSCORE by warning<KtElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val NAME_BASED_DESTRUCTURING_UNDERSCORE_WITHOUT_RENAMING by error<KtElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val NON_LOCAL_DESTRUCTURING_DECLARATION by error<KtDestructuringDeclaration>(
            PositioningStrategyKind.DESTRUCTURING_DECLARATION_ENTRIES
        )
    }

    val MPP_PROJECTS by object : DiagnosticGroup("Multi-platform projects") {
        val EXPECTED_DECLARATION_WITH_BODY by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val EXPECTED_CLASS_CONSTRUCTOR_DELEGATION_CALL by error<KtConstructorDelegationCall>()
        val EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER by error<KtParameter>()
        val EXPECTED_ENUM_CONSTRUCTOR by error<KtConstructor<*>>()
        val EXPECTED_ENUM_ENTRY_WITH_BODY by error<KtEnumEntry>(PositioningStrategyKind.EXPECT_ACTUAL_MODIFIER)
        val EXPECTED_PROPERTY_INITIALIZER by error<KtExpression>()

        // TODO: need to cover `by` as well as delegate expression
        val EXPECTED_DELEGATED_PROPERTY by error<KtExpression>()
        val EXPECTED_LATEINIT_PROPERTY by error<KtModifierListOwner>(PositioningStrategyKind.LATEINIT_MODIFIER)
        val SUPERTYPE_INITIALIZED_IN_EXPECTED_CLASS by error<KtElement>(PositioningStrategyKind.SUPERTYPE_INITIALIZED_IN_EXPECTED_CLASS_DIAGNOSTIC)
        val EXPECTED_PRIVATE_DECLARATION by error<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER)
        val EXPECTED_EXTERNAL_DECLARATION by error<KtModifierListOwner>(PositioningStrategyKind.EXTERNAL_MODIFIER)
        val EXPECTED_TAILREC_FUNCTION by error<KtModifierListOwner>(PositioningStrategyKind.TAILREC_MODIFIER)
        val IMPLEMENTATION_BY_DELEGATION_IN_EXPECT_CLASS by error<KtDelegatedSuperTypeEntry>()

        val ACTUAL_TYPE_ALIAS_NOT_TO_CLASS by error<KtTypeAlias>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val ACTUAL_TYPE_ALIAS_TO_CLASS_WITH_DECLARATION_SITE_VARIANCE by error<KtTypeAlias>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val ACTUAL_TYPE_ALIAS_WITH_USE_SITE_VARIANCE by error<KtTypeAlias>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val ACTUAL_TYPE_ALIAS_WITH_COMPLEX_SUBSTITUTION by error<KtTypeAlias>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val ACTUAL_TYPE_ALIAS_TO_NULLABLE_TYPE by error<KtTypeAlias>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val ACTUAL_TYPE_ALIAS_TO_NOTHING by error<KtTypeAlias>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val ACTUAL_FUNCTION_WITH_DEFAULT_ARGUMENTS by error<KtFunction>(PositioningStrategyKind.PARAMETERS_WITH_DEFAULT_VALUE)
        val DEFAULT_ARGUMENTS_IN_EXPECT_WITH_ACTUAL_TYPEALIAS by error<KtTypeAlias> {
            parameter<FirClassSymbol<*>>("expectClassSymbol")
            parameter<Collection<FirCallableSymbol<*>>>("members")
        }
        val DEFAULT_ARGUMENTS_IN_EXPECT_ACTUALIZED_BY_FAKE_OVERRIDE by error<KtClass>(PositioningStrategyKind.SUPERTYPES_LIST) {
            parameter<FirRegularClassSymbol>("expectClassSymbol")
            parameter<Collection<FirNamedFunctionSymbol>>("members")
        }
        val EXPECTED_FUNCTION_SOURCE_WITH_DEFAULT_ARGUMENTS_NOT_FOUND by error<PsiElement>()

        val ACTUAL_WITHOUT_EXPECT by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME_ONLY) {
            parameter<Symbol>("declaration")
            parameter<Map<out ExpectActualMatchingCompatibility, Collection<Symbol>>>("compatibility")
        }

        val expectActualIncompatibilityError = error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME_ONLY) {
            parameter<Symbol>("expectDeclaration")
            parameter<Symbol>("actualDeclaration")
            parameter<String>("reason")
        }

        val EXPECT_ACTUAL_INCOMPATIBLE_CLASS_TYPE_PARAMETER_COUNT by expectActualIncompatibilityError

        // Callables
        val EXPECT_ACTUAL_INCOMPATIBLE_RETURN_TYPE by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_EQUALITY_BOUNDS by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_PARAMETER_NAMES by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_CONTEXT_PARAMETER_NAMES by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_TYPE_PARAMETER_NAMES by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_VALUE_PARAMETER_VARARG by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_VALUE_PARAMETER_NOINLINE by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_VALUE_PARAMETER_CROSSINLINE by expectActualIncompatibilityError

        // Functions
        val EXPECT_ACTUAL_INCOMPATIBLE_FUNCTION_MODIFIERS_DIFFERENT by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_FUNCTION_MODIFIERS_NOT_SUBSET by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_PARAMETERS_WITH_DEFAULT_VALUES_IN_EXPECT_ACTUALIZED_BY_FAKE_OVERRIDE by expectActualIncompatibilityError

        // Properties
        val EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_KIND by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_LATEINIT_MODIFIER by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_CONST_MODIFIER by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_SETTER_VISIBILITY by expectActualIncompatibilityError

        // Classifiers
        val EXPECT_ACTUAL_INCOMPATIBLE_CLASS_KIND by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_FUN_INTERFACE_MODIFIER by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_SUPERTYPES by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_NESTED_TYPE_ALIAS by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_ENUM_ENTRIES by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_ILLEGAL_REQUIRES_OPT_IN by expectActualIncompatibilityError

        // Common
        val EXPECT_ACTUAL_INCOMPATIBLE_MODALITY by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_VISIBILITY by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_CLASS_TYPE_PARAMETER_UPPER_BOUNDS by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_TYPE_PARAMETER_VARIANCE by expectActualIncompatibilityError
        val EXPECT_ACTUAL_INCOMPATIBLE_TYPE_PARAMETER_REIFIED by expectActualIncompatibilityError

        val EXPECT_ACTUAL_INCOMPATIBLE_CLASS_SCOPE by error<KtNamedDeclaration>(PositioningStrategyKind.ACTUAL_DECLARATION_NAME) {
            parameter<Symbol>("actualClass")
            parameter<Symbol>("expectMemberDeclaration")
            parameter<Symbol>("actualMemberDeclaration")
            parameter<String>("reason")
        }

        val EXPECT_REFINEMENT_ANNOTATION_WRONG_TARGET by error<KtNamedDeclaration>(
            PositioningStrategyKind.DECLARATION_NAME
        )

        val AMBIGUOUS_EXPECTS by error<KtNamedDeclaration>(PositioningStrategyKind.EXPECT_ACTUAL_MODIFIER) {
            parameter<Symbol>("declaration")
            parameter<Collection<FirModuleData>>("modules")
        }

        val NO_ACTUAL_CLASS_MEMBER_FOR_EXPECTED_CLASS by error<KtNamedDeclaration>(PositioningStrategyKind.ACTUAL_DECLARATION_NAME) {
            parameter<Symbol>("declaration")
            parameter<List<Pair<Symbol, Map<out ExpectActualMatchingCompatibility.Mismatch, Collection<Symbol>>>>>("members")
        }

        val ACTUAL_MISSING by error<KtNamedDeclaration>(PositioningStrategyKind.ACTUAL_DECLARATION_NAME)

        val EXPECT_REFINEMENT_ANNOTATION_MISSING by error<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)

        val EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING by warning<KtClassLikeDeclaration>(PositioningStrategyKind.EXPECT_ACTUAL_MODIFIER)

        val NOT_A_MULTIPLATFORM_COMPILATION by error<PsiElement>()

        val EXPECT_ACTUAL_OPT_IN_ANNOTATION by error<KtNamedDeclaration>(PositioningStrategyKind.EXPECT_ACTUAL_MODIFIER)

        val ACTUAL_TYPEALIAS_TO_SPECIAL_ANNOTATION by error<KtTypeAlias>(PositioningStrategyKind.TYPEALIAS_TYPE_REFERENCE) {
            parameter<ClassId>("typealiasedClassId")
        }

        val ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT by warning<KtElement>(PositioningStrategyKind.DECLARATION_NAME_ONLY) {
            parameter<Symbol>("expectSymbol")
            parameter<Symbol>("actualSymbol")
            parameter<KtSourceElement?>("actualAnnotationTargetSourceElement")
            parameter<ExpectActualAnnotationsIncompatibilityType<FirAnnotation>>("incompatibilityType")
        }

        // Same as expectActualIncompatibilityError, but warning
        val ACTUAL_IGNORABILITY_NOT_MATCH_EXPECT by warning<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME_ONLY) {
            parameter<Symbol>("expectDeclaration")
            parameter<ReturnValueStatus>("expectIgnorability")
            parameter<Symbol>("actualDeclaration")
            parameter<ReturnValueStatus>("actualIgnorability")
        }

        val OPTIONAL_DECLARATION_OUTSIDE_OF_ANNOTATION_ENTRY by error<PsiElement>()

        val OPTIONAL_DECLARATION_USAGE_IN_NON_COMMON_SOURCE by error<PsiElement>()

        val OPTIONAL_EXPECTATION_NOT_ON_EXPECTED by error<PsiElement>()
    }

    val CONTROL_FLOW by object : DiagnosticGroup("Control flow diagnostics") {
        val UNINITIALIZED_VARIABLE by error<KtExpression> {
            parameter<FirPropertySymbol>("variable")
        }
        val UNINITIALIZED_PARAMETER by error<KtSimpleNameExpression> {
            parameter<FirValueParameterSymbol>("parameter")
        }
        val UNINITIALIZED_ENUM_ENTRY by error<KtExpression>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirEnumEntrySymbol>("enumEntry")
        }
        val UNINITIALIZED_ENUM_COMPANION by error<KtExpression>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<FirRegularClassSymbol>("enumClass")
        }
        val VAL_REASSIGNMENT by error<KtExpression>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<FirVariableSymbol<*>>("variable")
        }
        val VAL_REASSIGNMENT_VIA_BACKING_FIELD_ERROR by error<KtExpression>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<FirBackingFieldSymbol>("property")
        }
        val CAPTURED_VAL_INITIALIZATION by error<KtExpression> {
            parameter<FirPropertySymbol>("property")
        }
        val CAPTURED_MEMBER_VAL_INITIALIZATION by error<KtExpression> {
            parameter<FirPropertySymbol>("property")
        }
        val NON_INLINE_MEMBER_VAL_INITIALIZATION by error<KtExpression> {
            parameter<FirPropertySymbol>("property")
        }
        val SETTER_PROJECTED_OUT by error<KtBinaryExpression>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
            parameter<String>("projection")
            parameter<FirPropertySymbol>("property")
        }
        val WRONG_INVOCATION_KIND by warning<PsiElement> {
            parameter<Symbol>("declaration")
            parameter<EventOccurrencesRange>("requiredRange")
            parameter<EventOccurrencesRange>("actualRange")
        }
        val LEAKED_IN_PLACE_LAMBDA by warning<PsiElement> {
            parameter<Symbol>("lambda")
        }
        val VARIABLE_WITH_NO_TYPE_NO_INITIALIZER by error<KtVariableDeclaration>(PositioningStrategyKind.DECLARATION_NAME)

        val INITIALIZATION_BEFORE_DECLARATION by error<KtExpression> {
            parameter<Symbol>("property")
        }
        val INITIALIZATION_BEFORE_DECLARATION_WARNING by warning<KtExpression> {
            parameter<Symbol>("property")
        }
        val UNREACHABLE_CODE by warning<KtElement>(PositioningStrategyKind.UNREACHABLE_CODE) {
            parameter<Set<KtSourceElement>>("reachable")
            parameter<Set<KtSourceElement>>("unreachable")
        }
        val SENSELESS_COMPARISON by warning<KtExpression> {
            parameter<Boolean>("compareResult")
        }
        val SENSELESS_NULL_IN_WHEN by warning<KtElement>()
        val TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM by error<KtExpression>()

        val RETURN_VALUE_NOT_USED by warning<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Name?>("functionName")
        }
        val RETURN_VALUE_NOT_USED_COERCION by warning<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Name?>("functionName")
        }
    }

    val NULLABILITY by object : DiagnosticGroup("Nullability") {
        val NULL_FOR_NONNULL_TYPE by error<PsiElement> {
            parameter<ConeKotlinType>("expectedType")
        }
        val UNSAFE_CALL by error<PsiElement>(PositioningStrategyKind.DOT_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
            parameter<FirExpression?>("receiverExpression")
        }
        val UNSAFE_IMPLICIT_INVOKE_CALL by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
        }
        val UNSAFE_INFIX_CALL by error<KtExpression>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
            parameter<FirExpression>("receiverExpression")
            parameter<String>("operator")
            parameter<FirExpression?>("argumentExpression")
        }
        val UNSAFE_OPERATOR_CALL by error<KtExpression>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
            parameter<FirExpression>("receiverExpression")
            parameter<String>("operator")
            parameter<FirExpression?>("argumentExpression")
        }
        val UNSAFE_CALLABLE_REFERENCE by error<PsiElement>(PositioningStrategyKind.DOT_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
        }
        val ITERATOR_ON_NULLABLE by error<KtExpression>() {
            parameter<ConeKotlinType>("actualType")
        }
        val COMPONENT_FUNCTION_ON_NULLABLE by error<KtExpression> {
            parameter<Name>("componentFunctionName")
            parameter<ConeKotlinType>("destructingType")
        }
        val UNEXPECTED_SAFE_CALL by error<PsiElement>(PositioningStrategyKind.SAFE_ACCESS)
        val UNNECESSARY_SAFE_CALL by warning<PsiElement>(PositioningStrategyKind.SAFE_ACCESS) {
            parameter<String>("kind")
            parameter<ConeKotlinType>("receiverType")
        }
        val UNNECESSARY_NOT_NULL_ASSERTION by warning<KtExpression>(PositioningStrategyKind.OPERATOR) {
            parameter<ConeKotlinType>("receiverType")
        }
        val NOT_NULL_ASSERTION_ON_LAMBDA_EXPRESSION by warning<KtExpression>(PositioningStrategyKind.OPERATOR)
        val NOT_NULL_ASSERTION_ON_CALLABLE_REFERENCE by warning<KtExpression>(PositioningStrategyKind.OPERATOR)
        val USELESS_ELVIS by warning<KtBinaryExpression>(PositioningStrategyKind.USELESS_ELVIS) {
            parameter<ConeKotlinType>("receiverType")
        }
        val USELESS_ELVIS_RIGHT_IS_NULL by warning<KtBinaryExpression>(PositioningStrategyKind.USELESS_ELVIS)
        val USELESS_ELVIS_LEFT_IS_NULL by warning<KtBinaryExpression>(PositioningStrategyKind.USELESS_ELVIS_LEFT)
    }

    val CASTS_AND_IS_CHECKS by object : DiagnosticGroup("Casts and is-checks") {
        val CANNOT_CHECK_FOR_ERASED by error<PsiElement> {
            parameter<ConeKotlinType>("type")
        }
        val UNSAFE_CAST_RELYING_ON_NULL by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.OPERATOR)
        val SAFE_CAST_RELYING_ON_NULL by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.OPERATOR)
        val CAST_NEVER_SUCCEEDS by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.OPERATOR)
        val USELESS_CAST by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.AS_TYPE)
        val UNCHECKED_CAST by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.AS_TYPE) {
            parameter<ConeKotlinType>("originalType")
            parameter<ConeKotlinType>("targetType")
        }
        val NUMERIC_CAST_NEVER_SUCCEEDS_BUT_CAN_BE_REPLACED_WITH_TO_CALL by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.AS_TYPE) {
            parameter<ConeKotlinType>("targetType")
        }
        val INTEGER_LITERAL_CAST_INSTEAD_OF_TO_CALL by warning<KtBinaryExpressionWithTypeRHS>(PositioningStrategyKind.AS_TYPE) {
            parameter<ConeKotlinType>("targetType")
        }
        val IMPOSSIBLE_IS_CHECK_ERROR by error<KtElement> {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val IMPOSSIBLE_IS_CHECK_WARNING by warning<KtElement> {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val IMPOSSIBLE_IS_CHECK_DEPRECATION by deprecationError<KtElement>(LanguageFeature.TurnTypeCheckWarningsIntoErrors) {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_ERROR by error<KtElement> {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_WARNING by warning<KtElement> {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_DEPRECATION by deprecationError<KtElement>(LanguageFeature.TurnTypeCheckWarningsIntoErrors) {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val USELESS_IS_CHECK by warning<KtElement> {
            parameter<Boolean>("compileTimeCheckResult")
        }
        val IS_ENUM_ENTRY by error<KtElement>()
        val DYNAMIC_NOT_ALLOWED by error<KtElement>()
        val ENUM_ENTRY_AS_TYPE by error<KtElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
    }

    val WHEN_EXPRESSIONS by object : DiagnosticGroup("When expressions") {
        val EXPECTED_CONDITION by error<KtWhenCondition>()
        val NO_ELSE_IN_WHEN by error<KtWhenExpression>(PositioningStrategyKind.WHEN_EXPRESSION) {
            parameter<List<WhenMissingCase>>("missingWhenCases")
            parameter<String>("description")
        }
        val MISSING_BRANCH_FOR_NON_ABSTRACT_SEALED_CLASS by warning<KtWhenExpression>(PositioningStrategyKind.WHEN_EXPRESSION) {
            parameter<List<WhenMissingCase>>("missingWhenCases")
        }
        val INVALID_IF_AS_EXPRESSION by error<KtIfExpression>(PositioningStrategyKind.IF_EXPRESSION)
        val ELSE_MISPLACED_IN_WHEN by error<KtWhenEntry>(PositioningStrategyKind.ELSE_ENTRY)
        val REDUNDANT_ELSE_IN_WHEN by warning<KtWhenEntry>(PositioningStrategyKind.ELSE_ENTRY)
        val ILLEGAL_DECLARATION_IN_WHEN_SUBJECT by error<KtElement> {
            parameter<String>("illegalReason")
        }
        val COMMA_IN_WHEN_CONDITION_WITHOUT_ARGUMENT by error<PsiElement>(PositioningStrategyKind.COMMAS)
        val DUPLICATE_BRANCH_CONDITION_IN_WHEN by warning<KtElement>()
        val CONFUSING_BRANCH_CONDITION_ERROR by error<PsiElement>()
        val WRONG_CONDITION_SUGGEST_GUARD by error<PsiElement>(PositioningStrategyKind.OPERATOR)

        val COMMA_IN_WHEN_CONDITION_WITH_WHEN_GUARD by error<PsiElement>(PositioningStrategyKind.WHEN_GUARD)
        val WHEN_GUARD_WITHOUT_SUBJECT by error<PsiElement>(PositioningStrategyKind.WHEN_GUARD)
        val INFERRED_INVISIBLE_WHEN_TYPE_WARNING by warning<KtElement> {
            parameter<ConeKotlinType>("whenType")
            parameter<String>("syntaxConstructionName")
        }
    }

    val CONTEXT_TRACKING by object : DiagnosticGroup("Context tracking") {
        val TYPE_PARAMETER_IS_NOT_AN_EXPRESSION by error<KtSimpleNameExpression> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }
        val TYPE_PARAMETER_ON_LHS_OF_DOT by error<KtSimpleNameExpression> {
            parameter<FirTypeParameterSymbol>("typeParameter")
        }
        val NO_COMPANION_OBJECT by error<KtExpression>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<FirClassLikeSymbol<*>>("klass")
            parameter<FirConstructorSymbol?>("suggestedConstructor")
        }
        val EXPRESSION_EXPECTED_PACKAGE_FOUND by error<KtExpression>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
    }

    val FUNCTION_CONTRACTS by object : DiagnosticGroup("Function contracts") {
        val ERROR_IN_CONTRACT_DESCRIPTION by error<KtElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED) {
            parameter<String>("reason")
        }
        val CONTRACT_NOT_ALLOWED by error<KtElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<String>("reason")
        }
    }

    val CONVENTIONS by object : DiagnosticGroup("Conventions") {
        val NO_GET_METHOD by error<KtArrayAccessExpression>(PositioningStrategyKind.ARRAY_ACCESS) {
            parameter<FirExpression?>("receiver")
            parameter<ConeKotlinType>("receiverType")
        }
        val NO_SET_METHOD by error<KtArrayAccessExpression>(PositioningStrategyKind.ARRAY_ACCESS) {
            parameter<FirExpression?>("receiver")
            parameter<ConeKotlinType>("receiverType")
        }
        val ITERATOR_MISSING by error<KtExpression>()
        val HAS_NEXT_MISSING by error<KtExpression>()
        val NEXT_MISSING by error<KtExpression>()
        val FOR_LOOP_OPERATOR_WILL_BECOME_ERROR by warning<KtExpression>() {
            parameter<String>("message")
        }
        val COMPONENT_FUNCTION_MISSING by error<PsiElement> {
            parameter<Name>("missingFunctionName")
            parameter<ConeKotlinType>("destructingType")
        }
        val DELEGATE_SPECIAL_FUNCTION_MISSING by error<KtExpression>(PositioningStrategyKind.PROPERTY_DELEGATE_BY_KEYWORD) {
            parameter<String>("expectedFunctionSignature")
            parameter<ConeKotlinType>("delegateType")
            parameter<String>("description")
        }

        val UNDERSCORE_IS_RESERVED by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER)
        val UNDERSCORE_USAGE_WITHOUT_BACKTICKS by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER)
        val RESOLVED_TO_UNDERSCORE_NAMED_CATCH_PARAMETER by warning<KtNameReferenceExpression>()
        val INVALID_CHARACTERS by error<PsiElement>(PositioningStrategyKind.NAME_IDENTIFIER) {
            parameter<String>("message")
        }

        val EQUALITY_NOT_APPLICABLE by error<KtBinaryExpression> {
            parameter<String>("operator")
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val EQUALITY_NOT_APPLICABLE_WARNING by warning<KtBinaryExpression> {
            parameter<String>("operator")
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val INCOMPATIBLE_ENUM_COMPARISON_ERROR by error<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val INCOMPATIBLE_ENUM_COMPARISON by warning<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val INCOMPATIBLE_STRUCTURAL_CLASS_COMPARISON by warning<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val FORBIDDEN_IDENTITY_EQUALS by error<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val FORBIDDEN_IDENTITY_EQUALS_WARNING by warning<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val DEPRECATED_IDENTITY_EQUALS by warning<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }
        val IMPLICIT_BOXING_IN_IDENTITY_EQUALS by warning<KtElement> {
            parameter<ConeKotlinType>("leftType")
            parameter<ConeKotlinType>("rightType")
        }

        val INC_DEC_SHOULD_NOT_RETURN_UNIT by error<KtExpression>(PositioningStrategyKind.OPERATOR)
        val ASSIGNMENT_OPERATOR_SHOULD_RETURN_UNIT by error<KtExpression>(PositioningStrategyKind.OPERATOR) {
            parameter<FirNamedFunctionSymbol>("functionSymbol")
            parameter<String>("operator")
        }
        val INITIALIZER_REQUIRED_FOR_DESTRUCTURING_DECLARATION by error<KtDestructuringDeclaration>()

        val NOT_FUNCTION_AS_OPERATOR by error<PsiElement>(PositioningStrategyKind.OPERATOR) {
            parameter<String>("elementName")
            parameter<FirBasedSymbol<*>>("elementSymbol")
        }

        val DSL_SCOPE_VIOLATION by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<FirBasedSymbol<*>>("calleeSymbol")
        }
        val RECEIVER_SHADOWED_BY_CONTEXT_PARAMETER by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<FirBasedSymbol<*>>("calleeSymbol")
            parameter<Boolean>("isDispatchOfMemberExtension")
            parameter<List<FirValueParameterSymbol>>("contextParameterSymbols")
        }
    }

    val TYPE_ALIAS by object : DiagnosticGroup("Type alias") {
        val RECURSIVE_TYPEALIAS_EXPANSION by error<KtElement>()
        val TYPEALIAS_SHOULD_EXPAND_TO_CLASS by error<KtElement> {
            parameter<ConeKotlinType>("expandedType")
        }
        val CONSTRUCTOR_OR_SUPERTYPE_ON_TYPEALIAS_WITH_TYPE_PROJECTION by deprecationError<KtElement>(
            LanguageFeature.ProhibitConstructorAndSupertypeOnTypealiasWithTypeProjection
        )
        val TYPEALIAS_EXPANSION_CAPTURES_OUTER_TYPE_PARAMETERS by error<KtElement> {
            parameter<Set<FirTypeParameterSymbol>>("outerTypeParameters")
        }
        val TYPEALIAS_EXPANDS_TO_COMPILER_REQUIRED_ANNOTATION by deprecationError<KtElement>(LanguageFeature.ForbidTypeAliasToCompilerRequiredAnnotation) {
            parameter<FirRegularClassSymbol>("annotation")
        }
        val EXPECTED_TYPEALIAS by error<KtElement>()
    }

    val EXTRA_CHECKERS by object : DiagnosticGroup("Extra checkers") {
        val REDUNDANT_VISIBILITY_MODIFIER by warning<KtModifierListOwner>(PositioningStrategyKind.VISIBILITY_MODIFIER)
        val REDUNDANT_MODALITY_MODIFIER by warning<KtModifierListOwner>(PositioningStrategyKind.MODALITY_MODIFIER)
        val REDUNDANT_RETURN_UNIT_TYPE by warning<KtElement>()
        val REDUNDANT_SINGLE_EXPRESSION_STRING_TEMPLATE by warning<PsiElement>()
        val CAN_BE_VAL by warning<KtDeclaration>(PositioningStrategyKind.VAL_OR_VAR_NODE)
        val CAN_BE_VAL_LATEINIT by warning<KtDeclaration>(PositioningStrategyKind.VAL_OR_VAR_NODE)
        val CAN_BE_VAL_DELAYED_INITIALIZATION by warning<KtDeclaration>(PositioningStrategyKind.VAL_OR_VAR_NODE)
        val REDUNDANT_CALL_OF_CONVERSION_METHOD by warning<PsiElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
        val ARRAY_EQUALITY_OPERATOR_CAN_BE_REPLACED_WITH_CONTENT_EQUALS by warning<KtExpression>(PositioningStrategyKind.OPERATOR) {
            parameter<String>("operator")
            parameter<String>("replacementPrefix")
        }
        val EMPTY_RANGE by warning<PsiElement>()
        val REDUNDANT_SETTER_PARAMETER_TYPE by warning<PsiElement>()
        val UNUSED_VARIABLE by warning<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val ASSIGNED_VALUE_IS_NEVER_READ by warning<PsiElement>()
        val VARIABLE_INITIALIZER_IS_REDUNDANT by warning<PsiElement>()
        val VARIABLE_NEVER_READ by warning<KtNamedDeclaration>(PositioningStrategyKind.DECLARATION_NAME)
        val USELESS_CALL_ON_NOT_NULL by warning<PsiElement>(PositioningStrategyKind.SELECTOR_BY_QUALIFIED)
        val UNUSED_ANONYMOUS_PARAMETER by warning<KtElement>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<FirValueParameterSymbol>("parameter")
        }
        val UNUSED_EXPRESSION by warning<PsiElement>()
        val UNUSED_LAMBDA_EXPRESSION by warning<PsiElement>()
    }

    val RETURNS by object : DiagnosticGroup("Returns") {
        val RETURN_NOT_ALLOWED by error<KtReturnExpression>(PositioningStrategyKind.RETURN_WITH_LABEL)
        val NOT_A_FUNCTION_LABEL by error<KtReturnExpression>(PositioningStrategyKind.RETURN_WITH_LABEL)
        val RETURN_IN_FUNCTION_WITH_EXPRESSION_BODY by error<KtReturnExpression>(PositioningStrategyKind.RETURN_WITH_LABEL)
        val RETURN_IN_FUNCTION_WITH_EXPRESSION_BODY_WARNING by warning<KtReturnExpression>(PositioningStrategyKind.RETURN_WITH_LABEL)
        val RETURN_IN_FUNCTION_WITH_EXPRESSION_BODY_AND_IMPLICIT_TYPE by error<KtReturnExpression>(
            PositioningStrategyKind.RETURN_WITH_LABEL
        )
        val NO_RETURN_IN_FUNCTION_WITH_BLOCK_BODY by error<KtDeclarationWithBody>(PositioningStrategyKind.DECLARATION_WITH_BODY)
        val REDUNDANT_RETURN by warning<KtReturnExpression>(PositioningStrategyKind.RETURN_WITH_LABEL)

        val ANONYMOUS_INITIALIZER_IN_INTERFACE by error<KtAnonymousInitializer>(PositioningStrategyKind.DECLARATION_SIGNATURE)
    }

    val INLINE by object : DiagnosticGroup("Inline") {
        val USAGE_IS_NOT_INLINABLE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("parameter")
        }

        val NON_LOCAL_RETURN_NOT_ALLOWED by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("parameter")
        }

        val NOT_YET_SUPPORTED_IN_INLINE by error<KtDeclaration>(PositioningStrategyKind.NOT_SUPPORTED_IN_INLINE_MOST_RELEVANT) {
            parameter<String>("message")
        }
        val NOT_YET_SUPPORTED_IN_INLINE_WARNING by warning<KtDeclaration>(PositioningStrategyKind.NOT_SUPPORTED_IN_INLINE_MOST_RELEVANT)

        val NOTHING_TO_INLINE by warning<KtDeclaration>(PositioningStrategyKind.NOT_SUPPORTED_IN_INLINE_MOST_RELEVANT)

        val NULLABLE_INLINE_PARAMETER by error<KtDeclaration> {
            parameter<FirValueParameterSymbol>("parameter")
            parameter<Symbol>("function")
        }

        val RECURSION_IN_INLINE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("symbol")
        }

        val NON_PUBLIC_CALL_FROM_PUBLIC_INLINE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("inlineDeclaration")
            parameter<Symbol>("referencedDeclaration")
        }

        val NON_PUBLIC_INLINE_CALL_FROM_PUBLIC_INLINE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("inlineDeclaration")
            parameter<Symbol>("referencedDeclaration")
        }

        val NON_PUBLIC_CALL_FROM_PUBLIC_INLINE_DEPRECATION by warning<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("inlineDeclaration")
            parameter<Symbol>("referencedDeclaration")
        }

        val NON_PUBLIC_DATA_COPY_CALL_FROM_PUBLIC_INLINE by deprecationError<KtElement>(
            LanguageFeature.ErrorAboutDataClassCopyVisibilityChange,
            PositioningStrategyKind.REFERENCE_BY_QUALIFIED
        ) {
            parameter<Symbol>("inlineDeclaration")
        }

        val PROTECTED_CONSTRUCTOR_CALL_FROM_PUBLIC_INLINE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("inlineDeclaration")
            parameter<Symbol>("referencedDeclaration")
        }

        val PROTECTED_CALL_FROM_PUBLIC_INLINE_ERROR by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("inlineDeclaration")
            parameter<Symbol>("referencedDeclaration")
        }

        val PRIVATE_CLASS_MEMBER_FROM_INLINE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("inlineDeclaration")
            parameter<Symbol>("referencedDeclaration")
        }

        val SUPER_CALL_FROM_PUBLIC_INLINE by error<KtElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("symbol")
        }

        val DECLARATION_CANT_BE_INLINED by error<KtDeclaration>(PositioningStrategyKind.INLINE_FUN_MODIFIER)
        val DECLARATION_CANT_BE_INLINED_DEPRECATION by deprecationError<KtDeclaration>(
            LanguageFeature.ProhibitInlineModifierOnPrimaryConstructorParameters,
            PositioningStrategyKind.INLINE_FUN_MODIFIER,
        )

        val OVERRIDE_BY_INLINE by warning<KtDeclaration>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)

        val INVALID_DEFAULT_FUNCTIONAL_PARAMETER_FOR_INLINE by error<KtElement> {
            parameter<FirValueParameterSymbol>("parameter")
        }

        val NOT_SUPPORTED_INLINE_PARAMETER_IN_INLINE_PARAMETER_DEFAULT_VALUE by error<KtElement> {
            parameter<FirValueParameterSymbol>("parameter")
        }

        val REIFIED_TYPE_PARAMETER_IN_OVERRIDE by error<KtElement>(PositioningStrategyKind.REIFIED_MODIFIER)

        val INLINE_PROPERTY_WITH_BACKING_FIELD by error<KtDeclaration>(PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS)
        val INLINE_PROPERTY_WITH_BACKING_FIELD_DEPRECATION by deprecationError<KtDeclaration>(
            LanguageFeature.ProhibitInlineModifierOnPrimaryConstructorParameters,
            PositioningStrategyKind.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS,
        )

        val ILLEGAL_INLINE_PARAMETER_MODIFIER by error<KtElement>(PositioningStrategyKind.INLINE_PARAMETER_MODIFIER)

        val INLINE_SUSPEND_FUNCTION_TYPE_UNSUPPORTED by error<KtParameter>()

        val INEFFICIENT_EQUALS_OVERRIDING_IN_VALUE_CLASS by warning<KtNamedFunction>(PositioningStrategyKind.DECLARATION_NAME) {
            parameter<ConeKotlinType>("type")
        }

        val INLINE_CLASS_DEPRECATED by warning<KtElement>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER) {
            parameter<String>("replacement")
        }

        val INLINE_CLASS_DEPRECATED_ERROR by error<KtElement>(PositioningStrategyKind.INLINE_OR_VALUE_MODIFIER) {
            parameter<String>("replacement")
        }

        val LESS_VISIBLE_TYPE_ACCESS_IN_INLINE by deprecationError<KtElement>(
            LanguageFeature.ForbidExposingLessVisibleTypesInInline,
            PositioningStrategyKind.REFERENCE_BY_QUALIFIED
        ) {
            parameter<EffectiveVisibility>("typeVisibility")
            parameter<ConeKotlinType>("type")
            parameter<EffectiveVisibility>("inlineVisibility")
        }

        val LESS_VISIBLE_TYPE_IN_INLINE_ACCESSED_SIGNATURE by deprecationError<KtElement>(
            LanguageFeature.ForbidExposingLessVisibleTypesInInline,
            PositioningStrategyKind.REFERENCE_BY_QUALIFIED
        ) {
            parameter<FirBasedSymbol<*>>("symbol")
            parameter<EffectiveVisibility>("typeVisibility")
            parameter<ConeKotlinType>("type")
            parameter<EffectiveVisibility>("inlineVisibility")
        }

        val CALLABLE_REFERENCE_TO_LESS_VISIBLE_DECLARATION_IN_INLINE by deprecationError<KtElement>(
            LanguageFeature.ForbidExposingLessVisibleTypesInInline,
            PositioningStrategyKind.REFERENCE_BY_QUALIFIED
        ) {
            parameter<FirBasedSymbol<*>>("symbol")
            parameter<EffectiveVisibility>("visibility")
            parameter<EffectiveVisibility>("inlineVisibility")
        }

        val CONTEXT_PARAMETER_MUST_BE_NOINLINE by error<KtDeclaration> {
            parameter<FirValueParameterSymbol>("parameter")
            parameter<Symbol>("function")
        }
    }

    val IMPORTS by object : DiagnosticGroup("Imports") {
        val CANNOT_ALL_UNDER_IMPORT_FROM_SINGLETON by error<KtImportDirective>(PositioningStrategyKind.IMPORT_LAST_NAME) {
            parameter<Name>("objectName")
        }

        val PACKAGE_CANNOT_BE_IMPORTED by error<KtImportDirective>(PositioningStrategyKind.IMPORT_LAST_NAME)

        val CANNOT_BE_IMPORTED by error<KtImportDirective>(PositioningStrategyKind.IMPORT_LAST_NAME) {
            parameter<Name>("name")
        }

        val CONFLICTING_IMPORT by error<KtImportDirective>(PositioningStrategyKind.IMPORT_ALIAS) {
            parameter<Name>("name")
        }

        val FUNCTION_TYPE_OF_TOO_LARGE_ARITY by error<KtElement>(PositioningStrategyKind.IMPORT_LAST_NAME) {
            parameter<ClassId>("classId")
            parameter<Int>("maxArity")
        }
        val K_SUSPEND_FUNCTION_TYPE_OF_DANGEROUSLY_LARGE_ARITY by warning<KtElement>(PositioningStrategyKind.IMPORT_LAST_NAME) {
            parameter<ClassId>("classId")
            parameter<Int>("maxArity")
        }

        val OPERATOR_RENAMED_ON_IMPORT by warning<KtImportDirective>(PositioningStrategyKind.IMPORT_LAST_NAME)

        val TYPEALIAS_AS_CALLABLE_QUALIFIER_IN_IMPORT by deprecationError<KtImportDirective>(
            LanguageFeature.ProhibitTypealiasAsCallableQualifierInImport,
            PositioningStrategyKind.IMPORT_LAST_BUT_ONE_NAME,
        ) {
            parameter<Name>("typealiasName")
            parameter<Name>("originalClassName")
        }
    }

    val SUSPEND by object : DiagnosticGroup("Suspend errors") {
        val ILLEGAL_SUSPEND_FUNCTION_CALL by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<Symbol>("suspendCallable")
        }
        val ILLEGAL_SUSPEND_PROPERTY_ACCESS by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED) {
            parameter<Symbol>("suspendCallable")
        }
        val NON_LOCAL_SUSPENSION_POINT by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val ILLEGAL_RESTRICTED_SUSPENDING_FUNCTION_CALL by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val NON_MODIFIER_FORM_FOR_BUILT_IN_SUSPEND by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val MODIFIER_FORM_FOR_NON_BUILT_IN_SUSPEND by error<PsiElement>(PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED)
        val MODIFIER_FORM_FOR_NON_BUILT_IN_SUSPEND_FUN_ERROR by error<PsiElement>(
            PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED
        )
        val RETURN_FOR_BUILT_IN_SUSPEND by error<KtReturnExpression>()
        val MIXING_SUSPEND_AND_NON_SUSPEND_SUPERTYPES by error<PsiElement>(PositioningStrategyKind.SUPERTYPES_LIST)
        val MIXING_FUNCTIONAL_KINDS_IN_SUPERTYPES by error<PsiElement>(PositioningStrategyKind.SUPERTYPES_LIST) {
            parameter<Set<FunctionTypeKind>>("kinds")
        }
    }

    val LABEL by object : DiagnosticGroup("label") {
        val REDUNDANT_LABEL_WARNING by warning<KtLabelReferenceExpression>(PositioningStrategyKind.LABEL)
        val MULTIPLE_LABELS_ARE_FORBIDDEN by error<KtLabelReferenceExpression>(PositioningStrategyKind.LABEL)
    }

    val ENUM_ENTRIES_DEPRECATIONS by object : DiagnosticGroup("Enum.entries resolve deprecations") {
        val DEPRECATED_ACCESS_TO_ENUM_ENTRY_COMPANION_PROPERTY by warning<PsiElement>()
        val DEPRECATED_ACCESS_TO_ENTRY_PROPERTY_FROM_ENUM by warning<PsiElement>()
        val DEPRECATED_ACCESS_TO_ENTRIES_PROPERTY by warning<PsiElement>()
        val DEPRECATED_ACCESS_TO_ENUM_ENTRY_PROPERTY_AS_REFERENCE by warning<PsiElement>(
            PositioningStrategyKind.REFERENCED_NAME_BY_QUALIFIED
        )
        val DEPRECATED_ACCESS_TO_ENTRIES_AS_QUALIFIER by warning<PsiElement>()
        val DECLARATION_OF_ENUM_ENTRY_ENTRIES by deprecationError<KtEnumEntry>(
            LanguageFeature.ForbidEnumEntryNamedEntries, PositioningStrategyKind.DECLARATION_NAME
        )
    }

    val COMPATIBILITY_ISSUES by object : DiagnosticGroup("Compatibility issues") {
        val INCOMPATIBLE_CLASS by error<PsiElement> {
            parameter<String>("presentableString")
            parameter<IncompatibleVersionErrorData<*>>("incompatibility")
        }
        val PRE_RELEASE_CLASS by error<PsiElement> {
            parameter<String>("presentableString")
            parameter<List<String>>("poisoningFeatures")
        }
        val IR_WITH_UNSTABLE_ABI_COMPILED_CLASS by error<PsiElement> {
            parameter<String>("presentableString")
        }
    }

    val BUILDER_INFERENCE by object : DiagnosticGroup("Builder inference") {
        val BUILDER_INFERENCE_STUB_RECEIVER by error<PsiElement> {
            parameter<Name>("typeParameterName")
            parameter<Name>("containingDeclarationName")
        }
        val BUILDER_INFERENCE_MULTI_LAMBDA_RESTRICTION by error<PsiElement> {
            parameter<Name>("typeParameterName")
            parameter<Name>("containingDeclarationName")
        }
    }

    val VERSION_OVERLOADS by object : DiagnosticGroup("Version Overloads") {
        val INVALID_VERSIONING_ON_NON_OPTIONAL by error<PsiElement>()
        val INVALID_VERSIONING_ON_NONFINAL_CLASS by error<PsiElement>()
        val INVALID_VERSIONING_ON_LOCAL_FUNCTION by error<PsiElement>()
        val INVALID_VERSIONING_ON_ANNOTATION_CLASS by error<PsiElement>()
        val INVALID_DEFAULT_VALUE_DEPENDENCY by error<PsiElement>() {
            parameter<MavenComparableVersion?>("lowestVersion")
            parameter<MavenComparableVersion?>("highestVersion")
        }
        val INVALID_NON_OPTIONAL_PARAMETER_POSITION by error<PsiElement>()
        val INVALID_VERSIONING_ON_RECEIVER_OR_CONTEXT_PARAMETER_POSITION by error<PsiElement>()
        val INVALID_VERSIONING_ON_VARARG by error<PsiElement>()
        val INVALID_VERSIONING_ON_VALUE_CLASS_PARAMETER by error<PsiElement>()
        val NON_ASCENDING_VERSION_ANNOTATION by error<PsiElement> {
            parameter<MavenComparableVersion?>("lowestVersion")
            parameter<MavenComparableVersion?>("highestVersion")
            parameter<FirCallableSymbol<*>>("sourceOfHighestVersion")
        }
    }

    val COMPANION_BLOCKS_AND_EXTENSIONS by object : DiagnosticGroup("Companion Blocks & Extensions") {
        val COMPANION_BLOCK_MEMBER_EXTENSION by error<PsiElement>(PositioningStrategyKind.DECLARATION_SIGNATURE)
        val COMPANION_BLOCK_LATEINIT_IN_INTERFACE by error<PsiElement>(PositioningStrategyKind.LATEINIT_MODIFIER)
        val PRIVATE_CONST_IN_INTERFACE by error<PsiElement>(PositioningStrategyKind.VISIBILITY_MODIFIER)
        val ILLEGAL_COMPANION_BLOCK by error<PsiElement> {
            parameter<String>("kind")
        }
        val COMPANION_BLOCK_NESTED by error<PsiElement>()
        val ILLEGAL_COMPANION_BLOCK_MEMBER by error<PsiElement>(PositioningStrategyKind.DECLARATION_SIGNATURE) {
            parameter<FirBasedSymbol<*>>("symbol")
        }

        val COMPANION_EXTENSION_RECEIVER_WITH_TYPE_ARGUMENTS by error<PsiElement> {
            parameter<ConeKotlinType>("type")
        }
        val COMPANION_EXTENSION_RECEIVER_IS_OBJECT by error<PsiElement> {
            parameter<FirClassLikeSymbol<*>>("type")
        }
        val COMPANION_EXTENSION_RECEIVER_IS_TYPE_PARAMETER by error<PsiElement> {
            parameter<FirTypeParameterSymbol>("type")
        }
        val COMPANION_EXTENSION_RECEIVER_ANNOTATED by error<PsiElement>()
        val COMPANION_EXTENSION_NULLABLE_RECEIVER by error<PsiElement>()
        val COMPANION_EXTENSION_UNION_RECEIVER by error<PsiElement>()
        val COMPANION_EXTENSION_ILLEGAL_RECEIVER by error<PsiElement> {
            parameter<ConeKotlinType>("type")
        }
        val UNRESOLVED_REFERENCE_WRONG_COMPANION_RECEIVER by error<PsiElement>(PositioningStrategyKind.REFERENCE_BY_QUALIFIED) {
            parameter<Symbol>("candidate")
            parameter<ClassId>("actualClass")
        }
    }

    val RICH_ERRORS by object : DiagnosticGroup("Rich Errors") {
        val NON_ERROR_CLASS_EXTENDS_RICH_ERROR by error<PsiElement>()
        val ERROR_CLASS_HAS_SUPERTYPE by error<PsiElement>()
        val ERROR_CLASS_HAS_TYPE_PARAMETER by error<PsiElement>()
        val NULLABLE_ERROR_COMPONENT_IN_UNION_TYPE by error<PsiElement>()
        val NULLABLE_NESTED_UNION_TYPE by error<PsiElement>()
        val NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE by error<PsiElement>()
        val NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE by error<PsiElement>()
        val MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR by error<PsiElement>()
        val NON_ERROR_SUPERTYPE by error<PsiElement>()
        val NON_ERROR_GET_CLASS_CALL by error<PsiElement>()
        val ACTUAL_TYPEALIAS_TO_NON_ERROR by error<PsiElement>()
        val NON_FINAL_RICH_ERROR_CLASS by error<PsiElement>(MODALITY_MODIFIER)
        val ACTUAL_TYPEALIAS_WITH_EXPECT_RICH_ERROR by error<PsiElement>()
        val TYPEALIAS_TO_UNION_TYPE_AS_QUALIFIER by error<PsiElement>()
        val MERGED_ERRORS_IN_SAFE_CALL by warning<PsiElement>(SELECTOR_BY_QUALIFIED) {
            parameter<ConeKotlinType>("receiverType")
            parameter<ConeKotlinType>("selectorReturnType")
            parameter<ConeKotlinType>("mergedErrorType")
        }
        val DYNAMIC_IN_UNION_TYPE by error<PsiElement>()
        val BOUNDED_BY_UNION_MULTIPLE_BOUNDS by error<PsiElement> {
            parameter<Name>("name")
            parameter<ConeKotlinType>("unionBound")
        }
    }
}

private val exposedVisibilityDiagnosticInit: DiagnosticBuilder.() -> Unit = {
    parameter<EffectiveVisibility>("elementVisibility")
    parameter<FirClassLikeSymbol<*>>("restrictingDeclaration")
    parameter<RelationToType>("relationToType")
    parameter<EffectiveVisibility>("restrictingVisibility")
}

private inline fun <reified P : PsiElement> AbstractDiagnosticGroup.exposedVisibilityError(
    positioningStrategyKind: PositioningStrategyKind = PositioningStrategyKind.DEFAULT
): PropertyDelegateProvider<Any?, ReadOnlyProperty<AbstractDiagnosticGroup, RegularDiagnosticData>> {
    return error<P>(positioningStrategyKind, exposedVisibilityDiagnosticInit)
}

private inline fun <reified P : PsiElement> AbstractDiagnosticGroup.exposedVisibilityWarning(
    positioningStrategyKind: PositioningStrategyKind = PositioningStrategyKind.DEFAULT
): PropertyDelegateProvider<Any?, ReadOnlyProperty<AbstractDiagnosticGroup, RegularDiagnosticData>> {
    return warning<P>(positioningStrategyKind, exposedVisibilityDiagnosticInit)
}

private inline fun <reified P : PsiElement> AbstractDiagnosticGroup.exposedVisibilityDeprecationError(
    languageFeature: LanguageFeature,
    positioningStrategyKind: PositioningStrategyKind = PositioningStrategyKind.DEFAULT
): PropertyDelegateProvider<Any?, ReadOnlyProperty<AbstractDiagnosticGroup, DeprecationDiagnosticData>> {
    return deprecationError<P>(languageFeature, positioningStrategyKind, exposedVisibilityDiagnosticInit)
}

typealias Symbol = FirBasedSymbol<*>
