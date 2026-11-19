/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(KaUnstableDiagnosticApi::class)

package org.jetbrains.kotlin.analysis.api.fir.diagnostics

import com.intellij.psi.PsiElement
import com.intellij.psi.impl.source.tree.LeafPsiElement
import org.jetbrains.kotlin.analysis.api.fir.components.toKaDeprecation
import org.jetbrains.kotlin.analysis.api.fir.components.toKaReturnValueStatus
import org.jetbrains.kotlin.analysis.api.fir.components.toKaWhenMissingCase
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.toKaContractInvocationKind
import org.jetbrains.kotlin.analysis.api.fir.symbols.asKaSymbolVisibility
import org.jetbrains.kotlin.analysis.api.fir.types.KaFirFunctionTypeFamily
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.psi
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithSource
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.analysis.diagnostics.js.FirJsErrors
import org.jetbrains.kotlin.fir.analysis.diagnostics.jvm.FirJvmErrors
import org.jetbrains.kotlin.fir.analysis.diagnostics.native.FirNativeErrors
import org.jetbrains.kotlin.fir.analysis.diagnostics.wasm.FirWasmErrors
import org.jetbrains.kotlin.fir.analysis.diagnostics.web.common.FirWebCommonErrors
import org.jetbrains.kotlin.fir.builder.FirSyntaxErrors
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtAnonymousInitializer
import org.jetbrains.kotlin.psi.KtArrayAccessExpression
import org.jetbrains.kotlin.psi.KtBackingField
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassLikeDeclaration
import org.jetbrains.kotlin.psi.KtClassLiteralExpression
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtCollectionLiteralExpression
import org.jetbrains.kotlin.psi.KtConstructor
import org.jetbrains.kotlin.psi.KtConstructorDelegationCall
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtDeclarationWithBody
import org.jetbrains.kotlin.psi.KtDelegatedSuperTypeEntry
import org.jetbrains.kotlin.psi.KtDestructuringDeclaration
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtExpressionWithLabel
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtLabelReferenceExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtModifierListOwner
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.KtPackageDirective
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtPrimaryConstructor
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPropertyAccessor
import org.jetbrains.kotlin.psi.KtReturnExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.KtSuperExpression
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.KtTypeParameter
import org.jetbrains.kotlin.psi.KtTypeProjection
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtVariableDeclaration
import org.jetbrains.kotlin.psi.KtWhenCondition
import org.jetbrains.kotlin.psi.KtWhenEntry
import org.jetbrains.kotlin.psi.KtWhenExpression

/*
 * This file was generated automatically
 * DO NOT MODIFY IT MANUALLY
 */

internal val KT_DIAGNOSTIC_CONVERTER: KaDiagnosticConverter = KaDiagnosticConverterBuilder.buildConverter {
    addConversions0()
    addConversions1()
    addConversions2()
    addConversions3()
    addConversions4()
    addConversions5()
    addConversions6()
    addConversions7()
    addConversions8()
    addConversions9()
    addConversions10()
    addConversions11()
    addConversions12()
    addConversions13()
    addConversions14()
    addConversions15()
    addConversions16()
    addConversions17()
    addConversions18()
    addConversions19()
    addConversions20()
    addConversions21()
    addConversions22()
    addConversions23()
    addConversions24()
    addConversions25()
    addConversions27()
    addConversions28()
    addConversions29()
    addConversions30()
    addConversions31()
    addConversions32()
    addConversions33()
    addConversions34()
    addConversions35()
    addConversions36()
    addConversions37()
    addConversions38()
    addConversions39()
    addConversions40()
    addConversions41()
    addConversions42()
    addConversions43()
    addConversions44()
    addConversions45()
    addConversions46()
    addConversions47()
    addConversions48()
    addConversions49()
    addConversions50()
    addConversions51()
    addConversions52()
    addConversions53()
    addConversions54()
    addConversions55()
    addConversions56()
    addConversions57()
    addConversions58()
    addConversions59()
    addConversions60()
    addConversions61()
    addConversions62()
    addConversions63()
    addConversions64()
    addConversions65()
    addConversions66()
    addConversions67()
    addConversions68()
    addConversions69()
    addConversions70()
    addConversions71()
    addConversions72()
    addConversions73()
    addConversions74()
    addConversions75()
    addConversions76()
    addConversions77()
    addConversions78()
    addConversions79()
    addConversions80()
    addConversions81()
    addConversions82()
    addConversions83()
    addConversions84()
    addConversions85()
    addConversions86()
    addConversions87()
    addConversions88()
    addConversions89()
    addConversions90()
    addConversions91()
    addConversions92()
    addConversions93()
    addConversions94()
    addConversions95()
    addConversions96()
    addConversions97()
    addConversions98()
    addConversions99()
    addConversions100()
    addConversions101()
    addConversions102()
    addConversions103()
    addConversions104()
    addConversions105()
    addConversions106()
    addConversions107()
    addConversions108()
    addConversions109()
    addConversions110()
    addConversions111()
    addConversions112()
    addConversions113()
    addConversions114()
    addConversions115()
    addConversions116()
    addConversions117()
    addConversions118()
    addConversions119()
    addConversions120()
    addConversions121()
    addConversions122()
    addConversions123()
    addConversions124()
    addConversions125()
    addConversions126()
    addConversions127()
    addConversions128()
    addConversions129()
    addConversions130()
    addConversions131()
    addConversions132()
    addConversions133()
    addConversions134()
    addConversions135()
    addConversions136()
    addConversions137()
    addConversions138()
    addConversions139()
    addConversions140()
    addConversions141()
    addConversions142()
    addConversions143()
    addConversions144()
    addConversions145()
    addConversions146()
    addConversions147()
    addConversions148()
    addConversions149()
    addConversions150()
    addConversions151()
    addConversions152()
    addConversions153()
    addConversions154()
    addConversions155()
    addConversions156()
    addConversions157()
    addConversions158()
    addConversions159()
    addConversions160()
    addConversions161()
    addConversions162()
    addConversions163()
    addConversions164()
    addConversions165()
    addConversions166()
    addConversions167()
    addConversions168()
    addConversions169()
    addConversions170()
    addConversions171()
    addConversions172()
    addConversions173()
    addConversions174()
    addConversions175()
    addConversions176()
    addConversions177()
    addConversions178()
    addConversions179()
    addConversions180()
    addConversions181()
    addConversions182()
    addConversions183()
    addConversions184()
    addConversions185()
    addConversions186()
    addConversions187()
    addConversions188()
    addConversions189()
    addConversions190()
    addConversions191()
    addConversions192()
    addConversions193()
    addConversions194()
    addConversions195()
    addConversions196()
    addConversions197()
    addConversions198()
    addConversions199()
}

private fun KaDiagnosticConverterBuilder.addConversions0() {
    add(FirErrors.TOO_MANY_CHARACTERS_IN_CHARACTER_LITERAL) { firDiagnostic ->
        TooManyCharactersInCharacterLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRAPPED_LHS_IN_ASSIGNMENT.warningFactory) { firDiagnostic ->
        WrappedLhsInAssignmentWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_LABEL) { firDiagnostic ->
        AmbiguousLabelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.CALL_TO_JS_NON_MODULE_WITH_MODULE_SYSTEM) { firDiagnostic ->
        CallToJsNonModuleWithModuleSystemImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MANY_LAMBDA_EXPRESSION_ARGUMENTS) { firDiagnostic ->
        ManyLambdaExpressionArgumentsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPARE_TO_TYPE_MISMATCH) { firDiagnostic ->
        CompareToTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_WITH_NON_CONST_INITIALIZER) { firDiagnostic ->
        ConstValWithNonConstInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_CLASS_TYPE_PARAMETER_COUNT) { firDiagnostic ->
        ExpectActualIncompatibleClassTypeParameterCountImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PACKAGE_CANNOT_BE_IMPORTED) { firDiagnostic ->
        PackageCannotBeImportedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.POSITIONED_VALUE_ARGUMENT_FOR_JAVA_ANNOTATION_WARNING) { firDiagnostic ->
        PositionedValueArgumentForJavaAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_WRONG_TARGET) { firDiagnostic ->
        JsNoRuntimeWrongTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions1() {
    add(FirErrors.ENUM_CLASS_CONSTRUCTOR_CALL) { firDiagnostic ->
        EnumClassConstructorCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VERSION_REQUIREMENT_DEPRECATION_ERROR) { firDiagnostic ->
        VersionRequirementDeprecationErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toMavenComparableVersion(),
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_IMPLEMENTED_BY_INHERITED_VAL.errorFactory) { firDiagnostic ->
        VarImplementedByInheritedValErrorImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDECLARATION) { firDiagnostic ->
        RedeclarationImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_ENUM_CONSTRUCTOR) { firDiagnostic ->
        ExpectedEnumConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CALLABLE_REFERENCES_TO_VARIADIC_OBJECTIVE_C_METHODS_ARE_NOT_SUPPORTED) { firDiagnostic ->
        CallableReferencesToVariadicObjectiveCMethodsAreNotSupportedImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions2() {
    add(FirErrors.WRONG_LONG_SUFFIX) { firDiagnostic ->
        WrongLongSuffixImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPLICIT_NOTHING_RETURN_TYPE) { firDiagnostic ->
        ImplicitNothingReturnTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ARRAY_EQUALITY_OPERATOR_CAN_BE_REPLACED_WITH_CONTENT_EQUALS) { firDiagnostic ->
        ArrayEqualityOperatorCanBeReplacedWithContentEqualsImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.INLINE_EXTERNAL_DECLARATION) { firDiagnostic ->
        InlineExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NON_ABSTRACT_MEMBER_OF_EXTERNAL_INTERFACE) { firDiagnostic ->
        NonAbstractMemberOfExternalInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.INTERNAL_WASM_EXPORT_NAME_AS_JS_EXPORT_NAME) { firDiagnostic ->
        InternalWasmExportNameAsJsExportNameImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions3() {
    add(FirErrors.DSL_MARKER_PROPAGATES_TO_MANY) { firDiagnostic ->
        DslMarkerPropagatesToManyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_CLASS_HAS_INAPPLICABLE_PARAMETER_TYPE) { firDiagnostic ->
        WillBecomeValueClassHasInapplicableParameterTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPONENT_FUNCTION_RETURN_TYPE_MISMATCH) { firDiagnostic ->
        ComponentFunctionReturnTypeMismatchImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_INITIALIZER_NO_BACKING_FIELD) { firDiagnostic ->
        PropertyInitializerNoBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ENUM_ENTRY_AS_TYPE) { firDiagnostic ->
        EnumEntryAsTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_PROPERTY_WITH_BACKING_FIELD_DEPRECATION.warningFactory) { firDiagnostic ->
        InlinePropertyWithBackingFieldDeprecationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_ACCESS_TO_ENUM_ENTRY_PROPERTY_AS_REFERENCE) { firDiagnostic ->
        DeprecatedAccessToEnumEntryPropertyAsReferenceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions4() {
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_ON_MEMBER) { firDiagnostic ->
        JsModuleProhibitedOnMemberImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_INTRINSIC_CALL_ON_NON_ACCESSIBLE_PROPERTY) { firDiagnostic ->
        LateinitIntrinsicCallOnNonAccessiblePropertyImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_CLASS_SCOPE) { firDiagnostic ->
        ExpectActualIncompatibleClassScopeImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firSymbolBuilder.buildSymbol(firDiagnostic.c),
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CAN_BE_VAL_DELAYED_INITIALIZATION) { firDiagnostic ->
        CanBeValDelayedInitializationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions5() {
    add(FirErrors.INNER_ON_TOP_LEVEL_SCRIPT_CLASS.warningFactory) { firDiagnostic ->
        InnerOnTopLevelScriptClassWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROTECTED_CONSTRUCTOR_NOT_IN_SUPER_CALL) { firDiagnostic ->
        ProtectedConstructorNotInSuperCallImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_MEMBER_INCORRECTLY_DELEGATED.warningFactory) { firDiagnostic ->
        AbstractMemberIncorrectlyDelegatedWarningImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_RESTRICTED_SUSPENDING_FUNCTION_CALL) { firDiagnostic ->
        IllegalRestrictedSuspendingFunctionCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_LOCAL_FUNCTION) { firDiagnostic ->
        InvalidVersioningOnLocalFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_JS_EXPORT_TARGET_VISIBILITY) { firDiagnostic ->
        WrongJsExportTargetVisibilityImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JSCODE_INVALID_PARAMETER_NAME) { firDiagnostic ->
        JscodeInvalidParameterNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.STRING_AS_VARIADIC_OBJC_PARAM_IS_AMBIGUOUS) { firDiagnostic ->
        StringAsVariadicObjcParamIsAmbiguousImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions6() {
    add(FirErrors.CLASS_LITERAL_LHS_NOT_A_CLASS) { firDiagnostic ->
        ClassLiteralLhsNotAClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNUSED_EXPRESSION) { firDiagnostic ->
        UnusedExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REPEATED_ANNOTATION_WITH_CONTAINER) { firDiagnostic ->
        RepeatedAnnotationWithContainerImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_EXPORTED_DECLARATION) { firDiagnostic ->
        WrongExportedDeclarationImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.UNCHECKED_CAST_TO_EXTERNAL_INTERFACE) { firDiagnostic ->
        UncheckedCastToExternalInterfaceImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.FORWARD_DECLARATION_AS_CLASS_LITERAL) { firDiagnostic ->
        ForwardDeclarationAsClassLiteralImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions7() {
    add(FirErrors.EXPLICIT_DELEGATION_CALL_REQUIRED) { firDiagnostic ->
        ExplicitDelegationCallRequiredImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONFLICTING_PROJECTION) { firDiagnostic ->
        ConflictingProjectionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_WHEN_NO_EXPLICIT_OVERRIDE_DEPRECATION.errorFactory) { firDiagnostic ->
        MultipleDefaultsInheritedFromSupertypesWhenNoExplicitOverrideDeprecationErrorImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_TYPE_MISMATCH_BY_DELEGATION) { firDiagnostic ->
        ReturnTypeMismatchByDelegationImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_INVOCATION_KIND) { firDiagnostic ->
        WrongInvocationKindImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaContractInvocationKind(),
            firDiagnostic.c.toKaContractInvocationKind(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.ENUM_CLASS_IN_EXTERNAL_DECLARATION_WARNING) { firDiagnostic ->
        EnumClassInExternalDeclarationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions8() {
    add(FirErrors.OTHER_ERROR) { firDiagnostic ->
        OtherErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSUPPORTED_ARRAY_LITERAL_OUTSIDE_OF_ANNOTATION.errorFactory) { firDiagnostic ->
        UnsupportedArrayLiteralOutsideOfAnnotationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_MODIFIER_FOR_TARGET) { firDiagnostic ->
        DeprecatedModifierForTargetImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNING_SINGLE_ELEMENT_TO_VARARG_IN_NAMED_FORM_ANNOTATION.warningFactory) { firDiagnostic ->
        AssigningSingleElementToVarargInNamedFormAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_OR_BE_ABSTRACT) { firDiagnostic ->
        MustBeInitializedOrBeAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_WITH_EXPLICIT_FIELD_AND_ACCESSORS) { firDiagnostic ->
        PropertyWithExplicitFieldAndAccessorsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_TAILREC_FUNCTION) { firDiagnostic ->
        ExpectedTailrecFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REIFIED_TYPE_PARAMETER_IN_OVERRIDE) { firDiagnostic ->
        ReifiedTypeParameterInOverrideImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE) { firDiagnostic ->
        NonErrorComponentWrongPositionInUnionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_IN_INTERFACE) { firDiagnostic ->
        SynchronizedInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions9() {
    add(FirErrors.OPT_IN_MARKER_ON_OVERRIDE_WARNING) { firDiagnostic ->
        OptInMarkerOnOverrideWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_SETTER_PARAMETER_TYPE) { firDiagnostic ->
        WrongSetterParameterTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_KIND) { firDiagnostic ->
        ExpectActualIncompatiblePropertyKindImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.ENUM_JVM_RECORD) { firDiagnostic ->
        EnumJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions10() {
    add(FirErrors.MISSING_DEPENDENCY_CLASS_IN_LAMBDA_RECEIVER) { firDiagnostic ->
        MissingDependencyClassInLambdaReceiverImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROJECTION_IN_TYPE_OF_ANNOTATION_MEMBER.warningFactory) { firDiagnostic ->
        ProjectionInTypeOfAnnotationMemberWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_TYPE_MISMATCH_ON_INHERITANCE) { firDiagnostic ->
        PropertyTypeMismatchOnInheritanceImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEFAULT_VALUE_NOT_ALLOWED_IN_OVERRIDE) { firDiagnostic ->
        DefaultValueNotAllowedInOverrideImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.PROPERTY_MUST_BE_VAR) { firDiagnostic ->
        PropertyMustBeVarImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions11() {
    add(FirErrors.CONFLICTING_PROJECTION_IN_CALLABLE_REFERENCE_WARNING) { firDiagnostic ->
        ConflictingProjectionInCallableReferenceWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPRESSION_OF_NULLABLE_TYPE_IN_CLASS_LITERAL_LHS_WARNING) { firDiagnostic ->
        ExpressionOfNullableTypeInClassLiteralLhsWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INITIALIZATION_BEFORE_DECLARATION) { firDiagnostic ->
        InitializationBeforeDeclarationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.THROWS_IN_ANNOTATION.warningFactory) { firDiagnostic ->
        ThrowsInAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.INLINE_CLASS_IN_EXTERNAL_DECLARATION) { firDiagnostic ->
        InlineClassInExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.EXPORT_DECLARATION_WITH_CONTEXT_PARAMETERS) { firDiagnostic ->
        ExportDeclarationWithContextParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions12() {
    add(FirErrors.REDUNDANT_ANNOTATION) { firDiagnostic ->
        RedundantAnnotationImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_ON_EXTERNAL_INTERFACE) { firDiagnostic ->
        JsModuleProhibitedOnExternalInterfaceImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CANNOT_EXTEND_IDENTITY_CLASSES) { firDiagnostic ->
        ValueClassCannotExtendIdentityClassesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_PROJECTION_USAGE) { firDiagnostic ->
        IllegalProjectionUsageImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_NON_OPTIONAL_PARAMETER_POSITION) { firDiagnostic ->
        InvalidNonOptionalParameterPositionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NO_REFLECTION_IN_CLASS_PATH) { firDiagnostic ->
        NoReflectionInClassPathImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INVALID_OBJC_HIDES_TARGETS) { firDiagnostic ->
        InvalidObjcHidesTargetsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions13() {
    add(FirErrors.BREAK_OR_CONTINUE_JUMPS_ACROSS_FUNCTION_BOUNDARY) { firDiagnostic ->
        BreakOrContinueJumpsAcrossFunctionBoundaryImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER) { firDiagnostic ->
        AbstractValueClassConstructorPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_NUMBER_OF_TYPE_ARGUMENTS_IN_LOCAL_CLASS_IN_LHS_WARNING) { firDiagnostic ->
        WrongNumberOfTypeArgumentsInLocalClassInLhsWarningImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NEXT_MISSING) { firDiagnostic ->
        NextMissingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUNCTION_TYPE_OF_TOO_LARGE_ARITY) { firDiagnostic ->
        FunctionTypeOfTooLargeArityImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions14() {
    add(FirErrors.ACTUAL_TYPE_ALIAS_TO_NOTHING) { firDiagnostic ->
        ActualTypeAliasToNothingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_DEFAULT_VALUE_DEPENDENCY) { firDiagnostic ->
        InvalidDefaultValueDependencyImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.CONCURRENT_HASH_MAP_CONTAINS_OPERATOR_ERROR) { firDiagnostic ->
        ConcurrentHashMapContainsOperatorErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions15() {
    add(FirErrors.DATA_CLASS_INVISIBLE_COPY_USAGE.warningFactory) { firDiagnostic ->
        DataClassInvisibleCopyUsageWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_CONST_VAL_USED_IN_CONSTANT_EXPRESSION) { firDiagnostic ->
        NonConstValUsedInConstantExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ITERATOR_AMBIGUITY) { firDiagnostic ->
        IteratorAmbiguityImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXTENSION_PROPERTY_MUST_HAVE_ACCESSORS_OR_BE_ABSTRACT) { firDiagnostic ->
        ExtensionPropertyMustHaveAccessorsOrBeAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_INTRINSIC_CALL_ON_NON_LATEINIT) { firDiagnostic ->
        LateinitIntrinsicCallOnNonLateinitImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPECHECKER_HAS_RUN_INTO_RECURSIVE_PROBLEM) { firDiagnostic ->
        TypecheckerHasRunIntoRecursiveProblemImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANONYMOUS_INITIALIZER_IN_INTERFACE) { firDiagnostic ->
        AnonymousInitializerInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_SERIALIZABLE_LAMBDA_ON_INLINED_FUNCTION_LITERALS.errorFactory) { firDiagnostic ->
        JvmSerializableLambdaOnInlinedFunctionLiteralsErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.OVERRIDING_EXTERNAL_FUN_WITH_OPTIONAL_PARAMS) { firDiagnostic ->
        OverridingExternalFunWithOptionalParamsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions16() {
    add(FirErrors.DUPLICATE_PARAMETER_NAME_IN_FUNCTION_TYPE) { firDiagnostic ->
        DuplicateParameterNameInFunctionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.HAS_NEXT_FUNCTION_AMBIGUITY) { firDiagnostic ->
        HasNextFunctionAmbiguityImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCONSISTENT_BACKING_FIELD_TYPE) { firDiagnostic ->
        InconsistentBackingFieldTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_AS_CALLABLE_QUALIFIER_IN_IMPORT.warningFactory) { firDiagnostic ->
        TypealiasAsCallableQualifierInImportWarningImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_IN_ANNOTATION.errorFactory) { firDiagnostic ->
        SynchronizedInAnnotationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_STATIC_NOT_IN_OBJECT) { firDiagnostic ->
        JsStaticNotInObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions17() {
    add(FirErrors.NO_CONSTRUCTOR) { firDiagnostic ->
        NoConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INSTANCE_ACCESS_BEFORE_SUPER_CALL) { firDiagnostic ->
        InstanceAccessBeforeSuperCallImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_RECEIVER_TYPE) { firDiagnostic ->
        ExposedReceiverTypeImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.GENERIC_THROWABLE_SUBCLASS) { firDiagnostic ->
        GenericThrowableSubclassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_FUNCTION_WITH_DEFAULT_ARGUMENTS) { firDiagnostic ->
        ActualFunctionWithDefaultArgumentsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_ON_CONST_OR_JVM_FIELD) { firDiagnostic ->
        JvmStaticOnConstOrJvmFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.UPPER_BOUND_CANNOT_BE_ARRAY) { firDiagnostic ->
        UpperBoundCannotBeArrayImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions18() {
    add(FirErrors.NO_GET_METHOD) { firDiagnostic ->
        NoGetMethodImpl(
            firDiagnostic.a?.source?.psi as? KtExpression,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_ALL_UNDER_IMPORT_FROM_SINGLETON) { firDiagnostic ->
        CannotAllUnderImportFromSingletonImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions19() {
    add(FirErrors.REPEATED_ANNOTATION_WARNING) { firDiagnostic ->
        RepeatedAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.HAS_NEXT_FUNCTION_TYPE_MISMATCH) { firDiagnostic ->
        HasNextFunctionTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_INTERSECTION_AS_REIFIED.errorFactory) { firDiagnostic ->
        TypeIntersectionAsReifiedErrorImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic.b.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_PROPERTY_IN_NON_ABSTRACT_CLASS) { firDiagnostic ->
        AbstractPropertyInNonAbstractClassImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions20() {
    add(FirJvmErrors.JAVA_CLASS_INHERITS_KT_PRIVATE_CLASS) { firDiagnostic ->
        JavaClassInheritsKtPrivateClassImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CYCLIC_INHERITANCE_HIERARCHY) { firDiagnostic ->
        CyclicInheritanceHierarchyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXTENSION_IN_CLASS_REFERENCE_NOT_ALLOWED) { firDiagnostic ->
        ExtensionInClassReferenceNotAllowedImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OVERRIDING_IGNORABLE_WITH_MUST_USE) { firDiagnostic ->
        OverridingIgnorableWithMustUseImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_FIELD_VISIBILITY_MUST_BE_LESS_PERMISSIVE) { firDiagnostic ->
        ExplicitFieldVisibilityMustBeLessPermissiveImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAL_REASSIGNMENT_VIA_BACKING_FIELD_ERROR) { firDiagnostic ->
        ValReassignmentViaBackingFieldErrorImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a.fir.propertySymbol),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_CLASS_PROPERTY_REFERENCE.warningFactory) { firDiagnostic ->
        JavaClassPropertyReferenceWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NESTED_JS_EXPORT) { firDiagnostic ->
        NestedJsExportImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.NON_EXTERNAL_TYPE_EXTENDS_EXTERNAL_TYPE) { firDiagnostic ->
        NonExternalTypeExtendsExternalTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions21() {
    add(FirErrors.VAL_OR_VAR_ON_LOOP_PARAMETER) { firDiagnostic ->
        ValOrVarOnLoopParameterImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RESTRICTED_RETENTION_FOR_EXPRESSION_ANNOTATION_ERROR) { firDiagnostic ->
        RestrictedRetentionForExpressionAnnotationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INNER_CLASS_INSIDE_VALUE_CLASS) { firDiagnostic ->
        InnerClassInsideValueClassImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_YET_SUPPORTED_IN_INLINE_WARNING) { firDiagnostic ->
        NotYetSupportedInInlineWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_BLOCK_LATEINIT_IN_INTERFACE) { firDiagnostic ->
        CompanionBlockLateinitInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_RECORD_NOT_LAST_VARARG_PARAMETER) { firDiagnostic ->
        JvmRecordNotLastVarargParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions22() {
    add(FirErrors.MISSING_DEPENDENCY_IN_INFERRED_TYPE_ANNOTATION.warningFactory) { firDiagnostic ->
        MissingDependencyInInferredTypeAnnotationWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_MODIFIER_FOR_TARGET) { firDiagnostic ->
        RedundantModifierForTargetImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNEXPECTED_TRAILING_LAMBDA_ON_A_NEW_LINE) { firDiagnostic ->
        UnexpectedTrailingLambdaOnANewLineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED_IN_TYPE_OPERATOR_OR_PARAMETER_BOUNDS.warningFactory) { firDiagnostic ->
        UpperBoundViolatedInTypeOperatorOrParameterBoundsWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DYNAMIC_SUPERTYPE) { firDiagnostic ->
        DynamicSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_OVERRIDDEN_BY_VAL_BY_DELEGATION) { firDiagnostic ->
        VarOverriddenByValByDelegationImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXTENSION_FUNCTION_SHADOWED_BY_MEMBER_PROPERTY_WITH_INVOKE) { firDiagnostic ->
        ExtensionFunctionShadowedByMemberPropertyWithInvokeImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_WITH_CONTROL_FLOW_IN_INITIALIZER) { firDiagnostic ->
        ConstValWithControlFlowInInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACCESSOR_FOR_DELEGATED_PROPERTY) { firDiagnostic ->
        AccessorForDelegatedPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONSTRUCTOR_OR_SUPERTYPE_ON_TYPEALIAS_WITH_TYPE_PROJECTION.warningFactory) { firDiagnostic ->
        ConstructorOrSupertypeOnTypealiasWithTypeProjectionWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USAGE_IS_NOT_INLINABLE) { firDiagnostic ->
        UsageIsNotInlinableImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_ERROR_COMPONENT_IN_UNION_TYPE) { firDiagnostic ->
        NullableErrorComponentInUnionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INAPPLICABLE_JVM_EXPOSE_BOXED_WITH_NAME) { firDiagnostic ->
        InapplicableJvmExposeBoxedWithNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.THROWS_LIST_EMPTY) { firDiagnostic ->
        ThrowsListEmptyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions23() {
    add(FirErrors.VALUE_CLASS_CANNOT_BE_RECURSIVE_VIA_TYPE_PARAMETERS.warningFactory) { firDiagnostic ->
        ValueClassCannotBeRecursiveViaTypeParametersWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONFLICTING_OVERLOADS) { firDiagnostic ->
        ConflictingOverloadsImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_VARARG_PARAMETERS) { firDiagnostic ->
        MultipleVarargParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_ERROR) { firDiagnostic ->
        ImpossibleIsCheckErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions24() {
    add(FirErrors.VAL_OR_VAR_ON_CATCH_PARAMETER) { firDiagnostic ->
        ValOrVarOnCatchParameterImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_TARGET_PROPERTY_HAS_NO_BACKING_FIELD) { firDiagnostic ->
        InapplicableTargetPropertyHasNoBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_TYPE_MISMATCH) { firDiagnostic ->
        ReturnTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.buildSymbol(firDiagnostic.c),
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FIELD_INITIALIZER_TYPE_MISMATCH) { firDiagnostic ->
        FieldInitializerTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SENSELESS_COMPARISON) { firDiagnostic ->
        SenselessComparisonImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DECLARATION_OF_ENUM_ENTRY_ENTRIES.errorFactory) { firDiagnostic ->
        DeclarationOfEnumEntryEntriesErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_OPEN_ABSTRACT) { firDiagnostic ->
        JvmExposeBoxedCannotExposeOpenAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions25() {
    add(FirErrors.WILL_BECOME_VALUE_CLASS_CANNOT_BE_CLONEABLE) { firDiagnostic ->
        WillBecomeValueClassCannotBeCloneableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_CALL_WITH_IMPLICIT_CONTEXT_RECEIVER) { firDiagnostic ->
        AmbiguousCallWithImplicitContextReceiverImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_ON_DEFINITELY_NOT_NULLABLE) { firDiagnostic ->
        NullableOnDefinitelyNotNullableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXTENSION_SHADOWED_BY_MEMBER) { firDiagnostic ->
        ExtensionShadowedByMemberImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_LOCAL_DESTRUCTURING_DECLARATION) { firDiagnostic ->
        NonLocalDestructuringDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_TYPE_PARAMETER_NAMES) { firDiagnostic ->
        ExpectActualIncompatibleTypeParameterNamesImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_ELSE_IN_WHEN) { firDiagnostic ->
        NoElseInWhenImpl(
            firDiagnostic.a.map { whenMissingCase ->
                whenMissingCase.toKaWhenMissingCase()
            },
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions27() {
    add(FirErrors.PLACEHOLDER_PROJECTION_IN_QUALIFIER) { firDiagnostic ->
        PlaceholderProjectionInQualifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.WRONG_MULTIPLE_INHERITANCE) { firDiagnostic ->
        WrongMultipleInheritanceImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_MARKER_ON_OVERRIDE) { firDiagnostic ->
        OptInMarkerOnOverrideImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_RETURN_TYPE_OF_OPERATOR_OF) { firDiagnostic ->
        NullableReturnTypeOfOperatorOfImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATE_SPECIAL_FUNCTION_NONE_APPLICABLE) { firDiagnostic ->
        DelegateSpecialFunctionNoneApplicableImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DYNAMIC_RECEIVER_NOT_ALLOWED) { firDiagnostic ->
        DynamicReceiverNotAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LOCAL_INTERFACE_NOT_ALLOWED) { firDiagnostic ->
        LocalInterfaceNotAllowedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCOMPATIBLE_ENUM_COMPARISON) { firDiagnostic ->
        IncompatibleEnumComparisonImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_RETURN_UNIT_TYPE) { firDiagnostic ->
        RedundantReturnUnitTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REPEATABLE_ANNOTATION_HAS_NESTED_CLASS_NAMED_CONTAINER_ERROR) { firDiagnostic ->
        RepeatableAnnotationHasNestedClassNamedContainerErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.STRING_AS_C_OR_OBJC_VARIADIC_ARGUMENT) { firDiagnostic ->
        StringAsCOrObjcVariadicArgumentImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions28() {
    add(FirErrors.KOTLIN_PACKAGE_USAGE) { firDiagnostic ->
        KotlinPackageUsageImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSUPPORTED_ARRAY_LITERAL_OUTSIDE_OF_ANNOTATION.warningFactory) { firDiagnostic ->
        UnsupportedArrayLiteralOutsideOfAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.POTENTIALLY_NON_REPORTED_ANNOTATION) { firDiagnostic ->
        PotentiallyNonReportedAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_FAKE_NAME_CLASH) { firDiagnostic ->
        JsFakeNameClashImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_VARARG_OVERLOADS_OF_OPERATOR_OF) { firDiagnostic ->
        MultipleVarargOverloadsOfOperatorOfImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DECLARATION_OF_ENUM_ENTRY_ENTRIES.warningFactory) { firDiagnostic ->
        DeclarationOfEnumEntryEntriesWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions29() {
    add(FirErrors.ASSIGNMENT_IN_EXPRESSION_CONTEXT) { firDiagnostic ->
        AssignmentInExpressionContextImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_VARIANCE_CONFLICT_IN_EXPANDED_TYPE) { firDiagnostic ->
        TypeVarianceConflictInExpandedTypeImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic.c,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.d),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions30() {
    add(FirErrors.EXPANSIVE_INHERITANCE_IN_JAVA) { firDiagnostic ->
        ExpansiveInheritanceInJavaImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.METHOD_OF_ANY_IMPLEMENTED_IN_INTERFACE) { firDiagnostic ->
        MethodOfAnyImplementedInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_ON_NON_PUBLIC_MEMBER) { firDiagnostic ->
        JvmStaticOnNonPublicMemberImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.EXTERNAL_ENUM_ENTRY_WITH_BODY) { firDiagnostic ->
        ExternalEnumEntryWithBodyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_IMPORT_ON_NON_EXTERNAL_DECLARATION) { firDiagnostic ->
        WasmImportOnNonExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions31() {
    add(FirErrors.NEW_INFERENCE_ERROR) { firDiagnostic ->
        NewInferenceErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.DATA_CLASS_COPY_JS_EXPORTABILITY_WILL_BE_CHANGED.warningFactory) { firDiagnostic ->
        DataClassCopyJsExportabilityWillBeChangedWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LOCAL_OBJECT_NOT_ALLOWED) { firDiagnostic ->
        LocalObjectNotAllowedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_EXTERNAL_ARGUMENT) { firDiagnostic ->
        JsExternalArgumentImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions32() {
    add(FirErrors.ERROR_FROM_JAVA_RESOLUTION) { firDiagnostic ->
        ErrorFromJavaResolutionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROJECTION_IN_IMMEDIATE_ARGUMENT_TO_SUPERTYPE) { firDiagnostic ->
        ProjectionInImmediateArgumentToSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.POTENTIALLY_NULLABLE_RETURN_TYPE_OF_OPERATOR_OF) { firDiagnostic ->
        PotentiallyNullableReturnTypeOfOperatorOfImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_SPREAD_OPERATOR_IN_NAMED_FORM_IN_ANNOTATION) { firDiagnostic ->
        RedundantSpreadOperatorInNamedFormInAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_CONTEXT_ARGUMENT) { firDiagnostic ->
        AmbiguousContextArgumentImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETERS_IN_OBJECT) { firDiagnostic ->
        TypeParametersInObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERRED_INVISIBLE_RETURN_TYPE_WARNING) { firDiagnostic ->
        InferredInvisibleReturnTypeWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_PUBLIC_CALL_FROM_PUBLIC_INLINE) { firDiagnostic ->
        NonPublicCallFromPublicInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NESTED_EXTERNAL_DECLARATION) { firDiagnostic ->
        NestedExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions33() {
    add(FirErrors.DATA_CLASS_NOT_PROPERTY_PARAMETER) { firDiagnostic ->
        DataClassNotPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_WILL_BE_APPLIED_ALSO_TO_PROPERTY_OR_FIELD) { firDiagnostic ->
        AnnotationWillBeAppliedAlsoToPropertyOrFieldImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NAME_ON_PRIMARY_CONSTRUCTOR_PROHIBITED) { firDiagnostic ->
        JsNameOnPrimaryConstructorProhibitedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_EXPLICIT_VISIBILITY_IN_API_MODE) { firDiagnostic ->
        NoExplicitVisibilityInApiModeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_PROPERTY_WITHOUT_TYPE) { firDiagnostic ->
        LateinitPropertyWithoutTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_PARAMETER_NAMES) { firDiagnostic ->
        ExpectActualIncompatibleParameterNamesImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IS_ENUM_ENTRY) { firDiagnostic ->
        IsEnumEntryImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions34() {
    add(FirErrors.RETURN_TYPE_MISMATCH_OF_OPERATOR_OF) { firDiagnostic ->
        ReturnTypeMismatchOfOperatorOfImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETERS_IN_ENUM) { firDiagnostic ->
        TypeParametersInEnumImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABBREVIATED_NOTHING_RETURN_TYPE) { firDiagnostic ->
        AbbreviatedNothingReturnTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CLASSIFIER_REDECLARATION) { firDiagnostic ->
        ClassifierRedeclarationImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_FOR_BUILT_IN_SUSPEND) { firDiagnostic ->
        ReturnForBuiltInSuspendImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_TYPE_EXTENDS_NON_EXTERNAL_TYPE) { firDiagnostic ->
        ExternalTypeExtendsNonExternalTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions35() {
    add(FirErrors.INCONSISTENT_RETURN_TYPES_IN_OF_OVERLOADS) { firDiagnostic ->
        InconsistentReturnTypesInOfOverloadsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ARGUMENT_TYPE_MISMATCH) { firDiagnostic ->
        ArgumentTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic.d?.let { firSymbolBuilder.buildSymbol(it) },
            firDiagnostic.e.source!!.psi as KtExpression,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNMENT_TYPE_MISMATCH) { firDiagnostic ->
        AssignmentTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_TYPE_MISMATCH_ON_INHERITANCE) { firDiagnostic ->
        ReturnTypeMismatchOnInheritanceImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSAFE_CALLABLE_REFERENCE) { firDiagnostic ->
        UnsafeCallableReferenceImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INLINE_FROM_HIGHER_PLATFORM) { firDiagnostic ->
        InlineFromHigherPlatformImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_ON_WILL_BECOME_VALUE_CLASS) { firDiagnostic ->
        SynchronizedOnWillBecomeValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions36() {
    add(FirErrors.VAL_OR_VAR_ON_FUN_PARAMETER) { firDiagnostic ->
        ValOrVarOnFunParameterImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERRED_TYPE_VARIABLE_INTO_POSSIBLE_EMPTY_INTERSECTION) { firDiagnostic ->
        InferredTypeVariableIntoPossibleEmptyIntersectionImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_OR_FINAL_OR_ABSTRACT_WARNING) { firDiagnostic ->
        MustBeInitializedOrFinalOrAbstractWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNNECESSARY_LATEINIT) { firDiagnostic ->
        UnnecessaryLateinitImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions37() {
    add(FirErrors.ILLEGAL_CONST_EXPRESSION) { firDiagnostic ->
        IllegalConstExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MISSING_CONSTRUCTOR_KEYWORD) { firDiagnostic ->
        MissingConstructorKeywordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPERCLASS_NOT_ACCESSIBLE_FROM_INTERFACE) { firDiagnostic ->
        SuperclassNotAccessibleFromInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_EXPANSION_DEPRECATION_ERROR) { firDiagnostic ->
        TypealiasExpansionDeprecationErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NATIVE_GETTER_RETURN_TYPE_SHOULD_BE_NULLABLE) { firDiagnostic ->
        NativeGetterReturnTypeShouldBeNullableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUN_INTERFACE_ABSTRACT_METHOD_WITH_DEFAULT_VALUE) { firDiagnostic ->
        FunInterfaceAbstractMethodWithDefaultValueImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_INTRINSIC_CALL_IN_INLINE_FUNCTION) { firDiagnostic ->
        LateinitIntrinsicCallInInlineFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SENSELESS_NULL_IN_WHEN) { firDiagnostic ->
        SenselessNullInWhenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNED_VALUE_IS_NEVER_READ) { firDiagnostic ->
        AssignedValueIsNeverReadImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNUSED_LAMBDA_EXPRESSION) { firDiagnostic ->
        UnusedLambdaExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions38() {
    add(FirErrors.NOT_A_CLASS) { firDiagnostic ->
        NotAClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETER_AS_REIFIED_ARRAY_ERROR) { firDiagnostic ->
        TypeParameterAsReifiedArrayErrorImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_ANONYMOUS_TYPE_INFERRED) { firDiagnostic ->
        AmbiguousAnonymousTypeInferredImpl(
            firDiagnostic.a.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_EXPECTS) { firDiagnostic ->
        AmbiguousExpectsImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firModuleData ->
                firModuleData.toKaModule()
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_CLASS_DEPRECATED_ERROR) { firDiagnostic ->
        InlineClassDeprecatedErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_RECEIVER_ANNOTATED) { firDiagnostic ->
        CompanionExtensionReceiverAnnotatedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_TYPE_MISMATCH) { firDiagnostic ->
        JavaTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions39() {
    add(FirErrors.MISSING_DEPENDENCY_CLASS) { firDiagnostic ->
        MissingDependencyClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CYCLIC_CONSTRUCTOR_DELEGATION_CALL) { firDiagnostic ->
        CyclicConstructorDelegationCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTEXT_PARAMETER_WITH_DEFAULT) { firDiagnostic ->
        ContextParameterWithDefaultImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_PRIVATE_DECLARATION) { firDiagnostic ->
        ExpectedPrivateDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_ELVIS) { firDiagnostic ->
        UselessElvisImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_DEPRECATION.warningFactory) { firDiagnostic ->
        ImpossibleIsCheckRelyingOnNullDeprecationWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPONENT_FUNCTION_MISSING) { firDiagnostic ->
        ComponentFunctionMissingImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.MUST_BE_OBJC_OBJECT_TYPE) { firDiagnostic ->
        MustBeObjcObjectTypeImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions40() {
    add(FirErrors.NESTED_CLASS_NOT_ALLOWED_IN_LOCAL.errorFactory) { firDiagnostic ->
        NestedClassNotAllowedInLocalErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NATIVE_INDEXER_CAN_NOT_HAVE_DEFAULT_ARGUMENTS) { firDiagnostic ->
        NativeIndexerCanNotHaveDefaultArgumentsImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INEFFICIENT_EQUALS_OVERRIDING_IN_VALUE_CLASS) { firDiagnostic ->
        InefficientEqualsOverridingInValueClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.DELEGATION_BY_DYNAMIC) { firDiagnostic ->
        DelegationByDynamicImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions41() {
    add(FirErrors.SEALED_SUPERTYPE) { firDiagnostic ->
        SealedSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_USAGE) { firDiagnostic ->
        OptInUsageImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY) { firDiagnostic ->
        ExpectValueClassWithNoPrimaryConstructorHasSecondaryImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_INFER_VISIBILITY_WARNING) { firDiagnostic ->
        CannotInferVisibilityWarningImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TAIL_RECURSION_IN_TRY_IS_NOT_SUPPORTED) { firDiagnostic ->
        TailRecursionInTryIsNotSupportedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LOCAL_VARIABLE_WITH_TYPE_PARAMETERS) { firDiagnostic ->
        LocalVariableWithTypeParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_TYPE_PARAMETER_REIFIED) { firDiagnostic ->
        ExpectActualIncompatibleTypeParameterReifiedImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_VARARG) { firDiagnostic ->
        InvalidVersioningOnVarargImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INAPPLICABLE_JVM_FIELD_WARNING) { firDiagnostic ->
        InapplicableJvmFieldWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.NESTED_WASM_EXPORT) { firDiagnostic ->
        NestedWasmExportImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions42() {
    add(FirErrors.ANNOTATION_ARGUMENT_KCLASS_LITERAL_OF_TYPE_PARAMETER_ERROR) { firDiagnostic ->
        AnnotationArgumentKclassLiteralOfTypeParameterErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_ARGUMENT_IS_NOT_MARKER) { firDiagnostic ->
        OptInArgumentIsNotMarkerImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPERATOR_RENAMED_ON_IMPORT) { firDiagnostic ->
        OperatorRenamedOnImportImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_ON_VALUE_CLASS.errorFactory) { firDiagnostic ->
        SynchronizedOnValueClassErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions43() {
    add(FirJsErrors.NATIVE_INDEXER_WRONG_PARAMETER_COUNT) { firDiagnostic ->
        NativeIndexerWrongParameterCountImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CANNOT_BE_RECURSIVE) { firDiagnostic ->
        ValueClassCannotBeRecursiveImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_JVM_INLINE) { firDiagnostic ->
        RedundantJvmInlineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_LATEINIT_PROPERTY) { firDiagnostic ->
        ExpectedLateinitPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_NULLABLE_RECEIVER) { firDiagnostic ->
        CompanionExtensionNullableReceiverImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions44() {
    add(FirErrors.ANNOTATION_ARGUMENT_WITH_CONTROL_FLOW_NOT_SUPPORTED) { firDiagnostic ->
        AnnotationArgumentWithControlFlowNotSupportedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_TYPE_MISMATCH_ON_INHERITANCE) { firDiagnostic ->
        VarTypeMismatchOnInheritanceImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNNAMED_VAR_PROPERTY) { firDiagnostic ->
        UnnamedVarPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_LABELS_ARE_FORBIDDEN) { firDiagnostic ->
        MultipleLabelsAreForbiddenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.UPPER_BOUND_VIOLATED_IN_TYPEALIAS_EXPANSION_BASED_ON_JAVA_ANNOTATIONS) { firDiagnostic ->
        UpperBoundViolatedInTypealiasExpansionBasedOnJavaAnnotationsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.EXTERNAL_DECLARATION_CANNOT_HAVE_BODY) { firDiagnostic ->
        ExternalDeclarationCannotHaveBodyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INCOMPATIBLE_THROWS_INHERITED) { firDiagnostic ->
        IncompatibleThrowsInheritedImpl(
            firDiagnostic.a.map { firRegularClassSymbol ->
                firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firRegularClassSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.EMPTY_OBJC_NAME) { firDiagnostic ->
        EmptyObjcNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions45() {
    add(FirErrors.GETTER_VISIBILITY_DIFFERS_FROM_PROPERTY_VISIBILITY) { firDiagnostic ->
        GetterVisibilityDiffersFromPropertyVisibilityImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RECURSIVE_TYPEALIAS_EXPANSION) { firDiagnostic ->
        RecursiveTypealiasExpansionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_RECORDS_ILLEGAL_BYTECODE_TARGET) { firDiagnostic ->
        JvmRecordsIllegalBytecodeTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_IMPORT_EXPORT_VARARG_PARAMETER) { firDiagnostic ->
        WasmImportExportVarargParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions46() {
    add(FirErrors.NESTED_CLASS_NOT_ALLOWED) { firDiagnostic ->
        NestedClassNotAllowedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUNCTION_CALL_EXPECTED) { firDiagnostic ->
        FunctionCallExpectedImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIMARY_CONSTRUCTOR_DELEGATION_CALL_EXPECTED) { firDiagnostic ->
        PrimaryConstructorDelegationCallExpectedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_QUALIFIER_PROHIBITED_ON_NON_TOP_LEVEL.warningFactory) { firDiagnostic ->
        JsQualifierProhibitedOnNonTopLevelWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REIFIED_TYPE_PARAMETER_ON_ALIAS.warningFactory) { firDiagnostic ->
        ReifiedTypeParameterOnAliasWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_MODIFIER_FORM_FOR_BUILT_IN_SUSPEND) { firDiagnostic ->
        NonModifierFormForBuiltInSuspendImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions47() {
    add(FirErrors.REPEATED_ANNOTATION) { firDiagnostic ->
        RepeatedAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OVERLOAD_RESOLUTION_AMBIGUITY) { firDiagnostic ->
        OverloadResolutionAmbiguityImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_BACKING_FIELD_IN_EXTENSION) { firDiagnostic ->
        ExplicitBackingFieldInExtensionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.K_SUSPEND_FUNCTION_TYPE_OF_DANGEROUSLY_LARGE_ARITY) { firDiagnostic ->
        KSuspendFunctionTypeOfDangerouslyLargeArityImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_NONFINAL_CLASS) { firDiagnostic ->
        InvalidVersioningOnNonfinalClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions48() {
    add(FirErrors.API_NOT_AVAILABLE) { firDiagnostic ->
        ApiNotAvailableImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RESOLUTION_TO_CLASSIFIER) { firDiagnostic ->
        ResolutionToClassifierImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_EAGER_INITIALIZATION.warningFactory) { firDiagnostic ->
        InapplicableEagerInitializationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROJECTION_ON_NON_CLASS_TYPE_ARGUMENT) { firDiagnostic ->
        ProjectionOnNonClassTypeArgumentImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERRIDE_CANNOT_BE_STATIC) { firDiagnostic ->
        OverrideCannotBeStaticImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.EXPOSED_NOT_EXPORTED_SUPER_INTERFACE.warningFactory) { firDiagnostic ->
        ExposedNotExportedSuperInterfaceWarningImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JSCODE_WRONG_CONTEXT) { firDiagnostic ->
        JscodeWrongContextImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions49() {
    add(FirErrors.INACCESSIBLE_OUTER_CLASS_RECEIVER) { firDiagnostic ->
        InaccessibleOuterClassReceiverImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FINAL_SUPERTYPE) { firDiagnostic ->
        FinalSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_OPEN) { firDiagnostic ->
        ValueClassOpenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATE_SPECIAL_FUNCTION_AMBIGUITY) { firDiagnostic ->
        DelegateSpecialFunctionAmbiguityImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_OBJECT_CUSTOM_EQUALS_OR_HASH_CODE) { firDiagnostic ->
        DataObjectCustomEqualsOrHashCodeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_FINAL_PROPERTY_WITH_EXPLICIT_BACKING_FIELD) { firDiagnostic ->
        NonFinalPropertyWithExplicitBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LESS_VISIBLE_TYPE_ACCESS_IN_INLINE.warningFactory) { firDiagnostic ->
        LessVisibleTypeAccessInInlineWarningImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.SPREAD_OPERATOR_IN_DYNAMIC_CALL) { firDiagnostic ->
        SpreadOperatorInDynamicCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions50() {
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_ON_VAR_IN_MODULE_FILE.errorFactory) { firDiagnostic ->
        JsModuleProhibitedOnVarInModuleFileErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPERATOR_MODIFIER_REQUIRED) { firDiagnostic ->
        OperatorModifierRequiredImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions51() {
    add(FirErrors.NULLABLE_TYPE_OF_ANNOTATION_MEMBER) { firDiagnostic ->
        NullableTypeOfAnnotationMemberImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNING_SINGLE_ELEMENT_TO_VARARG_IN_NAMED_FORM_FUNCTION.errorFactory) { firDiagnostic ->
        AssigningSingleElementToVarargInNamedFormFunctionErrorImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_WARNING) { firDiagnostic ->
        ImpossibleIsCheckRelyingOnNullWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_ON_ABSTRACT) { firDiagnostic ->
        SynchronizedOnAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_USELESS_ON_EXTERNAL_INTERFACE) { firDiagnostic ->
        JsNoRuntimeUselessOnExternalInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions52() {
    add(FirErrors.DEPRECATION) { firDiagnostic ->
        DeprecationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CATCH_PARAMETER_WITH_DEFAULT_VALUE) { firDiagnostic ->
        CatchParameterWithDefaultValueImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_CLASS_KIND) { firDiagnostic ->
        ExpectActualIncompatibleClassKindImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions53() {
    add(FirErrors.VALUE_CLASS_NOT_TOP_LEVEL) { firDiagnostic ->
        ValueClassNotTopLevelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_VARARG_ON_PARAMETER) { firDiagnostic ->
        UselessVarargOnParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_CONST_MODIFIER) { firDiagnostic ->
        ExpectActualIncompatiblePropertyConstModifierImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_ELSE_IN_WHEN) { firDiagnostic ->
        RedundantElseInWhenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INAPPLICABLE_JVM_FIELD) { firDiagnostic ->
        InapplicableJvmFieldImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_IMPORT_EXPORT_UNSUPPORTED_PARAMETER_TYPE) { firDiagnostic ->
        WasmImportExportUnsupportedParameterTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions54() {
    add(FirErrors.CLASS_IN_SUPERTYPE_FOR_ENUM) { firDiagnostic ->
        ClassInSupertypeForEnumImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPERTYPES_FOR_ANNOTATION_CLASS) { firDiagnostic ->
        SupertypesForAnnotationClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_CHANGE_ACCESS_PRIVILEGE_WARNING) { firDiagnostic ->
        CannotChangeAccessPrivilegeWarningImpl(
            firDiagnostic.a.asKaSymbolVisibility,
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_INTRINSIC_CALL_ON_NON_LITERAL) { firDiagnostic ->
        LateinitIntrinsicCallOnNonLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_BE_IMPORTED) { firDiagnostic ->
        CannotBeImportedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions55() {
    add(FirErrors.SUPER_NOT_AVAILABLE) { firDiagnostic ->
        SuperNotAvailableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_PROPERTY_TYPE) { firDiagnostic ->
        ExposedPropertyTypeImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_INTERSECTION_AS_REIFIED.warningFactory) { firDiagnostic ->
        TypeIntersectionAsReifiedWarningImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic.b.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_CONDITION_SUGGEST_GUARD) { firDiagnostic ->
        WrongConditionSuggestGuardImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETER_ON_LHS_OF_DOT) { firDiagnostic ->
        TypeParameterOnLhsOfDotImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_CLASS_ON_COMPANION) { firDiagnostic ->
        JavaClassOnCompanionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REPEATABLE_CONTAINER_HAS_NON_DEFAULT_PARAMETER_ERROR) { firDiagnostic ->
        RepeatableContainerHasNonDefaultParameterErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.INLINE_CLASS_IN_EXTERNAL_DECLARATION_WARNING) { firDiagnostic ->
        InlineClassInExternalDeclarationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions56() {
    add(FirErrors.INCOMPATIBLE_TYPES) { firDiagnostic ->
        IncompatibleTypesImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES) { firDiagnostic ->
        MultipleDefaultsInheritedFromSupertypesImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_ACCESS_TO_ENTRY_PROPERTY_FROM_ENUM) { firDiagnostic ->
        DeprecatedAccessToEntryPropertyFromEnumImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERLOADS_INTERFACE) { firDiagnostic ->
        OverloadsInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.RUNTIME_ANNOTATION_ON_LAMBDA_IS_NOT_RETAINED) { firDiagnostic ->
        RuntimeAnnotationOnLambdaIsNotRetainedImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions57() {
    add(FirErrors.VERSION_REQUIREMENT_DEPRECATION) { firDiagnostic ->
        VersionRequirementDeprecationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toMavenComparableVersion(),
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INITIALIZATION_BEFORE_DECLARATION_WARNING) { firDiagnostic ->
        InitializationBeforeDeclarationWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CALLABLE_REFERENCE_TO_LESS_VISIBLE_DECLARATION_IN_INLINE.warningFactory) { firDiagnostic ->
        CallableReferenceToLessVisibleDeclarationInInlineWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaSymbolVisibility(),
            firDiagnostic.c.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions58() {
    add(FirErrors.SUPERTYPE_NOT_INITIALIZED) { firDiagnostic ->
        SupertypeNotInitializedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CANNOT_BE_CLONEABLE) { firDiagnostic ->
        ValueClassCannotBeCloneableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_PARAMETER_WITHOUT_EXPLICIT_TYPE) { firDiagnostic ->
        ValueParameterWithoutExplicitTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPTIONAL_EXPECTATION_NOT_ON_EXPECTED) { firDiagnostic ->
        OptionalExpectationNotOnExpectedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FORBIDDEN_IDENTITY_EQUALS) { firDiagnostic ->
        ForbiddenIdentityEqualsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CAN_BE_VAL) { firDiagnostic ->
        CanBeValImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERLOADS_LOCAL) { firDiagnostic ->
        OverloadsLocalImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions59() {
    add(FirErrors.FLOAT_LITERAL_OUT_OF_RANGE) { firDiagnostic ->
        FloatLiteralOutOfRangeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_NAME_PROHIBITED_FOR_OVERRIDE) { firDiagnostic ->
        JsNameProhibitedForOverrideImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_SUSPICIOUS_BY_EQUALITY_BOUNDS) { firDiagnostic ->
        EqualitySuspiciousByEqualityBoundsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.d),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NAME_FOR_AMBIGUOUS_PARAMETER) { firDiagnostic ->
        NameForAmbiguousParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_INFER_IT_PARAMETER_TYPE) { firDiagnostic ->
        CannotInferItParameterTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LOCAL_VARIABLE_WITH_TYPE_PARAMETERS_WARNING) { firDiagnostic ->
        LocalVariableWithTypeParametersWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_WITHOUT_EXPECT) { firDiagnostic ->
        ActualWithoutExpectImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.mapKeys { [expectActualMatchingCompatibility, _] ->
                expectActualMatchingCompatibility.toKaExpectActualMatchingCompatibility()
            }.mapValues { [_, collection] -> 
                collection.map { firBasedSymbol ->
                                    firSymbolBuilder.buildSymbol(firBasedSymbol)
                                }
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions60() {
    add(FirErrors.SEALED_INHERITOR_IN_DIFFERENT_PACKAGE) { firDiagnostic ->
        SealedInheritorInDifferentPackageImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_BOUND_ARGUMENT_EXPANDS_TO_NON_STAR_PROJECTED) { firDiagnostic ->
        EqualityBoundArgumentExpandsToNonStarProjectedImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_OVERRIDE_CONFLICT) { firDiagnostic ->
        DataClassOverrideConflictImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OVERRIDE_BY_INLINE) { firDiagnostic ->
        OverrideByInlineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_LOCALS) { firDiagnostic ->
        JvmExposeBoxedCannotExposeLocalsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions61() {
    add(FirErrors.DEPRECATED_SINCE_KOTLIN_WITH_DEPRECATED_LEVEL) { firDiagnostic ->
        DeprecatedSinceKotlinWithDeprecatedLevelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_CLASS_CONSTRUCTOR_WRONG_PARAMETERS_SIZE) { firDiagnostic ->
        InlineClassConstructorWrongParametersSizeImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ERROR_GET_CLASS_CALL) { firDiagnostic ->
        NonErrorGetClassCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_FORBIDDEN_IS_CHECK) { firDiagnostic ->
        JsNoRuntimeForbiddenIsCheckImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT) { firDiagnostic ->
        JsNoRuntimeActualAnnotationsNotMatchExpectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions62() {
    add(FirErrors.TRIM_MARGIN_BLANK_PREFIX) { firDiagnostic ->
        TrimMarginBlankPrefixImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PLACEHOLDER_PROJECTION_IN_TYPEREF) { firDiagnostic ->
        PlaceholderProjectionInTyperefImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_USED_AS_ANNOTATION_ARGUMENT) { firDiagnostic ->
        AnnotationUsedAsAnnotationArgumentImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_PROPERTY_TYPE_IN_CONSTRUCTOR_ERROR) { firDiagnostic ->
        ExposedPropertyTypeInConstructorErrorImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_NOT_FINAL) { firDiagnostic ->
        ValueClassNotFinalImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_PROPERTY_IN_PRIMARY_CONSTRUCTOR_PARAMETERS) { firDiagnostic ->
        AbstractPropertyInPrimaryConstructorParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMMA_IN_WHEN_CONDITION_WITHOUT_ARGUMENT) { firDiagnostic ->
        CommaInWhenConditionWithoutArgumentImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.ANNOTATION_TARGETS_ONLY_IN_JAVA) { firDiagnostic ->
        AnnotationTargetsOnlyInJavaImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirSyntaxErrors.LEADING_WHITESPACE_REQUIRED) { firDiagnostic ->
        LeadingWhitespaceRequiredImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions63() {
    add(FirErrors.DEPRECATED_SINCE_KOTLIN_WITH_UNORDERED_VERSIONS) { firDiagnostic ->
        DeprecatedSinceKotlinWithUnorderedVersionsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_IN_FILE_WITH_JS_QUALIFIER) { firDiagnostic ->
        JsModuleProhibitedInFileWithJsQualifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_OPERATOR_MODIFIER) { firDiagnostic ->
        InapplicableOperatorModifierImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_INFER_RECEIVER_PARAMETER_TYPE) { firDiagnostic ->
        CannotInferReceiverParameterTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_EQUALITY_BOUNDS) { firDiagnostic ->
        ExpectActualIncompatibleEqualityBoundsImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_DEPRECATION.warningFactory) { firDiagnostic ->
        ImpossibleIsCheckDeprecationWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_PACKAGE_NAME_CANNOT_BE_EMPTY) { firDiagnostic ->
        JvmPackageNameCannotBeEmptyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_RECORD_NOT_VAL_PARAMETER) { firDiagnostic ->
        JvmRecordNotValParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JS_NAME_ON_PROPERTY_ACCESSOR) { firDiagnostic ->
        JsNameOnPropertyAccessorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions64() {
    add(FirErrors.EXTENDING_AN_ANNOTATION_CLASS.warningFactory) { firDiagnostic ->
        ExtendingAnAnnotationClassWarningImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_EXPLICIT_BACKING_FIELD) { firDiagnostic ->
        RedundantExplicitBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNRESOLVED_REFERENCE_WRONG_COMPANION_RECEIVER) { firDiagnostic ->
        UnresolvedReferenceWrongCompanionReceiverImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_RECORD_WITHOUT_PRIMARY_CONSTRUCTOR_PARAMETERS) { firDiagnostic ->
        JvmRecordWithoutPrimaryConstructorParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_ANONYMOUS_INITIALIZER) { firDiagnostic ->
        ExternalAnonymousInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions65() {
    add(FirErrors.UNSUPPORTED_SUSPEND_TEST) { firDiagnostic ->
        UnsupportedSuspendTestImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_USAGE_ERROR) { firDiagnostic ->
        OptInUsageErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_MODALITY) { firDiagnostic ->
        ExpectActualIncompatibleModalityImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.WHEN_SUBJECT_CAN_BE_NULL_IN_JAVA) { firDiagnostic ->
        WhenSubjectCanBeNullInJavaImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_BODY_OF_EXTERNAL_DECLARATION) { firDiagnostic ->
        WrongBodyOfExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions66() {
    add(FirErrors.NOT_A_LOOP_LABEL) { firDiagnostic ->
        NotALoopLabelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_FUNCTION_RETURN_TYPE) { firDiagnostic ->
        ExposedFunctionReturnTypeImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS) { firDiagnostic ->
        IdentitySensitiveOperationOnWillBecomeValueClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSUPPORTED_CONTEXTUAL_DECLARATION_CALL) { firDiagnostic ->
        UnsupportedContextualDeclarationCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIVATE_SETTER_FOR_ABSTRACT_PROPERTY) { firDiagnostic ->
        PrivateSetterForAbstractPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_NULLABLE_BACKING_FIELD) { firDiagnostic ->
        LateinitNullableBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BACKING_FIELD_FOR_DELEGATED_PROPERTY) { firDiagnostic ->
        BackingFieldForDelegatedPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_BE_THE_SAME_AS_JVM_NAME) { firDiagnostic ->
        JvmExposeBoxedCannotBeTheSameAsJvmNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions67() {
    add(FirErrors.INT_LITERAL_WITH_LEADING_ZEROS) { firDiagnostic ->
        IntLiteralWithLeadingZerosImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONDITION_TYPE_MISMATCH) { firDiagnostic ->
        ConditionTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COROUTINE_CONTEXT_AS_CONTEXT_PARAMETER_IS_RESERVED) { firDiagnostic ->
        CoroutineContextAsContextParameterIsReservedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DESTRUCTURING_SHORT_FORM_UNDERSCORE) { firDiagnostic ->
        DestructuringShortFormUnderscoreImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_VALUE_NOT_USED_COERCION) { firDiagnostic ->
        ReturnValueNotUsedCoercionImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_IN_FUNCTION_WITH_EXPRESSION_BODY) { firDiagnostic ->
        ReturnInFunctionWithExpressionBodyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_PACKAGE_NAME_MUST_BE_VALID_NAME) { firDiagnostic ->
        JvmPackageNameMustBeValidNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions68() {
    add(FirErrors.NESTED_CLASS_ACCESSED_VIA_INSTANCE_REFERENCE) { firDiagnostic ->
        NestedClassAccessedViaInstanceReferenceImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VARIABLE_WITH_NO_TYPE_NO_INITIALIZER) { firDiagnostic ->
        VariableWithNoTypeNoInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_SUSPEND_FUNCTION_CALL) { firDiagnostic ->
        IllegalSuspendFunctionCallImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.POSITIONED_VALUE_ARGUMENT_FOR_JAVA_ANNOTATION) { firDiagnostic ->
        PositionedValueArgumentForJavaAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.IMPLEMENTING_SUSPEND_FUNCTION_INTERFACE) { firDiagnostic ->
        ImplementingSuspendFunctionInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.CALL_TO_DEFINED_EXTERNALLY_FROM_NON_EXTERNAL_DECLARATION) { firDiagnostic ->
        CallToDefinedExternallyFromNonExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INCOMPATIBLE_OBJC_NAME_OVERRIDE) { firDiagnostic ->
        IncompatibleObjcNameOverrideImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firRegularClassSymbol ->
                firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firRegularClassSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.RESERVED_WORD_AS_JS_EXPORT_NAME) { firDiagnostic ->
        ReservedWordAsJsExportNameImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions69() {
    add(FirErrors.ANNOTATION_ON_SUPERCLASS_ERROR) { firDiagnostic ->
        AnnotationOnSuperclassErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_MODIFIER_TARGET) { firDiagnostic ->
        WrongModifierTargetImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPONENT_FUNCTION_ON_NULLABLE) { firDiagnostic ->
        ComponentFunctionOnNullableImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ERROR_IN_CONTRACT_DESCRIPTION) { firDiagnostic ->
        ErrorInContractDescriptionImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE) { firDiagnostic ->
        NonErrorComponentInNestedUnionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions70() {
    add(FirErrors.SUBCLASS_OPT_IN_ARGUMENT_IS_NOT_MARKER) { firDiagnostic ->
        SubclassOptInArgumentIsNotMarkerImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_TYPE_ARGUMENT_FOR_VARARG_PARAMETER_WARNING) { firDiagnostic ->
        IllegalTypeArgumentForVarargParameterWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGN_OPERATOR_AMBIGUITY) { firDiagnostic ->
        AssignOperatorAmbiguityImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTEXT_PARAMETERS_WITH_BACKING_FIELD) { firDiagnostic ->
        ContextParametersWithBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_CONTEXT_PARAMETER_NAMES) { firDiagnostic ->
        ExpectActualIncompatibleContextParameterNamesImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DECLARATION_CANT_BE_INLINED) { firDiagnostic ->
        DeclarationCantBeInlinedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_ON_VALUE_CLASS.warningFactory) { firDiagnostic ->
        SynchronizedOnValueClassWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNTHETIC_PROPERTY_WITHOUT_JAVA_ORIGIN) { firDiagnostic ->
        SyntheticPropertyWithoutJavaOriginImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions71() {
    add(FirErrors.ROOT_IDE_PACKAGE_DEPRECATED) { firDiagnostic ->
        RootIdePackageDeprecatedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SMARTCAST_TO_TYPE_VARIABLE) { firDiagnostic ->
        SmartcastToTypeVariableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_FILE_TARGET) { firDiagnostic ->
        InapplicableFileTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_TYPE_PARAMETER_BOUND_DEPRECATION_WARNING) { firDiagnostic ->
        ExposedTypeParameterBoundDeprecationWarningImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_CLASS_MEMBER_NOT_IMPLEMENTED) { firDiagnostic ->
        AbstractClassMemberNotImplementedImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_EXPANDS_TO_COMPILER_REQUIRED_ANNOTATION.warningFactory) { firDiagnostic ->
        TypealiasExpandsToCompilerRequiredAnnotationWarningImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REDUNDANT_REPEATABLE_ANNOTATION) { firDiagnostic ->
        RedundantRepeatableAnnotationImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_RECORD_EXTENDS_CLASS) { firDiagnostic ->
        JvmRecordExtendsClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SUBCLASS_CANT_CALL_COMPANION_PROTECTED_NON_STATIC) { firDiagnostic ->
        SubclassCantCallCompanionProtectedNonStaticImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_INTERFACE_AS_CLASS_LITERAL) { firDiagnostic ->
        ExternalInterfaceAsClassLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions72() {
    add(FirErrors.ILLEGAL_UNDERSCORE) { firDiagnostic ->
        IllegalUnderscoreImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INT_LITERAL_OUT_OF_RANGE) { firDiagnostic ->
        IntLiteralOutOfRangeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUNCTION_EXPECTED) { firDiagnostic ->
        FunctionExpectedImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PLUGIN_AMBIGUOUS_INTERCEPTED_SYMBOL) { firDiagnostic ->
        PluginAmbiguousInterceptedSymbolImpl(
            firDiagnostic.a.map { string ->
                string
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPLICIT_PROPERTY_TYPE_MAKES_BEHAVIOR_ORDER_DEPENDANT) { firDiagnostic ->
        ImplicitPropertyTypeMakesBehaviorOrderDependantImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RESERVED_MEMBER_FROM_INTERFACE_INSIDE_VALUE_CLASS) { firDiagnostic ->
        ReservedMemberFromInterfaceInsideValueClassImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATED_PROPERTY_INSIDE_WILL_BECOME_VALUE_CLASS) { firDiagnostic ->
        DelegatedPropertyInsideWillBecomeValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MEMBER_PROJECTED_OUT) { firDiagnostic ->
        MemberProjectedOutImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_TYPE_MISMATCH_ON_OVERRIDE) { firDiagnostic ->
        PropertyTypeMismatchOnOverrideImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MANY_IMPL_MEMBER_NOT_IMPLEMENTED) { firDiagnostic ->
        ManyImplMemberNotImplementedImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_IDENTITY_EQUALS) { firDiagnostic ->
        DeprecatedIdentityEqualsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BOUNDED_BY_UNION_MULTIPLE_BOUNDS) { firDiagnostic ->
        BoundedByUnionMultipleBoundsImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions73() {
    add(FirErrors.AMBIGUOUS_SUPER) { firDiagnostic ->
        AmbiguousSuperImpl(
            firDiagnostic.a.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OVERRIDING_FINAL_MEMBER) { firDiagnostic ->
        OverridingFinalMemberImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VIRTUAL_MEMBER_HIDDEN) { firDiagnostic ->
        VirtualMemberHiddenImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUN_INTERFACE_ABSTRACT_METHOD_WITH_TYPE_PARAMETERS) { firDiagnostic ->
        FunInterfaceAbstractMethodWithTypeParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_WITH_GETTER) { firDiagnostic ->
        ConstValWithGetterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_CANT_BE_USED_FOR_CONST_VAL) { firDiagnostic ->
        TypeCantBeUsedForConstValImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPLEMENTATION_BY_DELEGATION_IN_EXPECT_CLASS) { firDiagnostic ->
        ImplementationByDelegationInExpectClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEFAULT_ARGUMENTS_IN_EXPECT_ACTUALIZED_BY_FAKE_OVERRIDE) { firDiagnostic ->
        DefaultArgumentsInExpectActualizedByFakeOverrideImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firNamedFunctionSymbol ->
                firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firNamedFunctionSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LEAKED_IN_PLACE_LAMBDA) { firDiagnostic ->
        LeakedInPlaceLambdaImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_PUBLIC_INLINE_CALL_FROM_PUBLIC_INLINE) { firDiagnostic ->
        NonPublicInlineCallFromPublicInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_ANNOTATION_CLASS) { firDiagnostic ->
        InvalidVersioningOnAnnotationClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions74() {
    add(FirErrors.UNSUPPORTED_INHERITANCE_FROM_JAVA_MEMBER_REFERENCING_KOTLIN_FUNCTION) { firDiagnostic ->
        UnsupportedInheritanceFromJavaMemberReferencingKotlinFunctionImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAL_WITH_SETTER) { firDiagnostic ->
        ValWithSetterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VARIABLE_NEVER_READ) { firDiagnostic ->
        VariableNeverReadImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIVATE_CLASS_MEMBER_FROM_INLINE) { firDiagnostic ->
        PrivateClassMemberFromInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_MODULE_DOES_NOT_READ_UNNAMED_MODULE) { firDiagnostic ->
        JavaModuleDoesNotReadUnnamedModuleImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions75() {
    add(FirErrors.SMARTCAST_IMPOSSIBLE) { firDiagnostic ->
        SmartcastImpossibleImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b.source!!.psi as KtExpression,
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPEALIAS_WITH_EXPECT_RICH_ERROR) { firDiagnostic ->
        ActualTypealiasWithExpectRichErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JSCODE_UNSUPPORTED_FUNCTION_KIND) { firDiagnostic ->
        JscodeUnsupportedFunctionKindImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions76() {
    add(FirErrors.WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET) { firDiagnostic ->
        WrongAnnotationTargetWithUseSiteTargetImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic.c.mapNotNull { kotlinTarget ->
                kotlinTarget.toClosestKaAnnotationTarget()
            }.distinct(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_VARARG_OVERLOAD_OF_OPERATOR_OF) { firDiagnostic ->
        NoVarargOverloadOfOperatorOfImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_DEFAULT_WITH_COMPATIBILITY_NOT_IN_NO_COMPATIBILITY_MODE) { firDiagnostic ->
        JvmDefaultWithCompatibilityNotInNoCompatibilityModeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_DELEGATED_CONSTRUCTOR_CALL) { firDiagnostic ->
        ExternalDelegatedConstructorCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions77() {
    add(FirErrors.WILL_BECOME_VALUE_CLASS_EMPTY_CONSTRUCTOR) { firDiagnostic ->
        WillBecomeValueClassEmptyConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DYNAMIC_UPPER_BOUND) { firDiagnostic ->
        DynamicUpperBoundImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_TYPE_MISMATCH_ON_OVERRIDE) { firDiagnostic ->
        ReturnTypeMismatchOnOverrideImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_STATIC_ON_CONST) { firDiagnostic ->
        JsStaticOnConstImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions78() {
    add(FirErrors.MISSING_DEPENDENCY_CLASS_IN_TYPEALIAS) { firDiagnostic ->
        MissingDependencyClassInTypealiasImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_ARGUMENT_MUST_BE_ENUM_CONST) { firDiagnostic ->
        AnnotationArgumentMustBeEnumConstImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_IN_WHERE_CLAUSE_ERROR) { firDiagnostic ->
        AnnotationInWhereClauseErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_QUALIFIER_PROHIBITED_ON_NON_EXTERNAL.warningFactory) { firDiagnostic ->
        JsQualifierProhibitedOnNonExternalWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_TAIL_CALLS_FOUND) { firDiagnostic ->
        NoTailCallsFoundImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_NULL_ASSERTION_ON_LAMBDA_EXPRESSION) { firDiagnostic ->
        NotNullAssertionOnLambdaExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_SHOULD_EXPAND_TO_CLASS) { firDiagnostic ->
        TypealiasShouldExpandToClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_MODULE_DOES_NOT_EXPORT_PACKAGE) { firDiagnostic ->
        JavaModuleDoesNotExportPackageImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions79() {
    add(FirErrors.CONFLICTING_INHERITED_MEMBERS) { firDiagnostic ->
        ConflictingInheritedMembersImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_PUBLIC_DATA_COPY_CALL_FROM_PUBLIC_INLINE.errorFactory) { firDiagnostic ->
        NonPublicDataCopyCallFromPublicInlineErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_IN_ANNOTATION.warningFactory) { firDiagnostic ->
        JvmStaticInAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions80() {
    add(FirErrors.OVERRIDE_DEPRECATION) { firDiagnostic ->
        OverrideDeprecationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaDeprecation(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_ANNOTATION_ARGUMENT) { firDiagnostic ->
        AmbiguousAnnotationArgumentImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSAFE_OPERATOR_CALL) { firDiagnostic ->
        UnsafeOperatorCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b.source!!.psi as KtExpression,
            firDiagnostic.c,
            firDiagnostic.d?.source?.psi as? KtExpression,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_BLOCK_NESTED) { firDiagnostic ->
        CompanionBlockNestedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_SYNTHETIC_ON_DELEGATE) { firDiagnostic ->
        JvmSyntheticOnDelegateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions81() {
    add(FirErrors.NOT_A_SUPERTYPE) { firDiagnostic ->
        NotASupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANONYMOUS_SUSPEND_FUNCTION) { firDiagnostic ->
        AnonymousSuspendFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_VALUE_PARAMETER_VARARG) { firDiagnostic ->
        ExpectActualIncompatibleValueParameterVarargImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASI_EXTERNAL_NOT_TOP_LEVEL_FUNCTION) { firDiagnostic ->
        WasiExternalNotTopLevelFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions82() {
    add(FirErrors.SEALED_INHERITOR_IN_DIFFERENT_MODULE) { firDiagnostic ->
        SealedInheritorInDifferentModuleImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONSTRUCTOR_IN_OBJECT) { firDiagnostic ->
        ConstructorInObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_SINCE_KOTLIN_WITHOUT_ARGUMENTS) { firDiagnostic ->
        DeprecatedSinceKotlinWithoutArgumentsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_DELEGATED_PROPERTY) { firDiagnostic ->
        AbstractDelegatedPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_TYPE_ARGUMENTS_IN_PROPERTY_ACCESS) { firDiagnostic ->
        ExplicitTypeArgumentsInPropertyAccessImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_COMPANION_OBJECT) { firDiagnostic ->
        NoCompanionObjectImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b?.let { firSymbolBuilder.functionBuilder.buildConstructorSymbol(it) },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_SEALED_CONSTRUCTOR) { firDiagnostic ->
        JvmExposeBoxedCannotExposeSealedConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions83() {
    add(FirErrors.SELF_CALL_IN_NESTED_OBJECT_CONSTRUCTOR_ERROR) { firDiagnostic ->
        SelfCallInNestedObjectConstructorErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_INVISIBLE_COPY_USAGE.errorFactory) { firDiagnostic ->
        DataClassInvisibleCopyUsageErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DSL_MARKER_APPLIED_TO_WRONG_TARGET) { firDiagnostic ->
        DslMarkerAppliedToWrongTargetImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_ON_VAR) { firDiagnostic ->
        JsModuleProhibitedOnVarImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_PROPERTY_WITH_INITIALIZER) { firDiagnostic ->
        AbstractPropertyWithInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INITIALIZER_REQUIRED_FOR_DESTRUCTURING_DECLARATION) { firDiagnostic ->
        InitializerRequiredForDestructuringDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_RETURN_IN_FUNCTION_WITH_BLOCK_BODY) { firDiagnostic ->
        NoReturnInFunctionWithBlockBodyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPER_CALL_FROM_PUBLIC_INLINE) { firDiagnostic ->
        SuperCallFromPublicInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions84() {
    add(FirErrors.DELEGATION_IN_INTERFACE) { firDiagnostic ->
        DelegationInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_WITHOUT_PARAMETERS) { firDiagnostic ->
        DataClassWithoutParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_VALUE_CLASS) { firDiagnostic ->
        AbsenceOfPrimaryConstructorForValueClassImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIVATE_PROPERTY_IN_INTERFACE) { firDiagnostic ->
        PrivatePropertyInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.NATIVE_SPECIFIC_ATOMIC) { firDiagnostic ->
        NativeSpecificAtomicImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions85() {
    add(FirErrors.INTERFACE_AS_FUNCTION) { firDiagnostic ->
        InterfaceAsFunctionImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_ANNOTATION_TARGET) { firDiagnostic ->
        RedundantAnnotationTargetImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_NUMBER_OF_TYPE_ARGUMENTS_WARNING) { firDiagnostic ->
        WrongNumberOfTypeArgumentsWarningImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BACKING_FIELD_IN_INTERFACE) { firDiagnostic ->
        BackingFieldInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCOMPATIBLE_STRUCTURAL_CLASS_COMPARISON) { firDiagnostic ->
        IncompatibleStructuralClassComparisonImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_RETURN) { firDiagnostic ->
        RedundantReturnImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_MODULE_DOES_NOT_DEPEND_ON_MODULE) { firDiagnostic ->
        JavaModuleDoesNotDependOnModuleImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions86() {
    add(FirErrors.INVISIBLE_REFERENCE) { firDiagnostic ->
        InvisibleReferenceImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.asKaSymbolVisibility,
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INITIALIZER_TYPE_MISMATCH) { firDiagnostic ->
        InitializerTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED_IN_TYPE_OPERATOR_OR_PARAMETER_BOUNDS.errorFactory) { firDiagnostic ->
        UpperBoundViolatedInTypeOperatorOrParameterBoundsErrorImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_LATEINIT_MODIFIER) { firDiagnostic ->
        ExpectActualIncompatiblePropertyLateinitModifierImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MISSING_BRANCH_FOR_NON_ABSTRACT_SEALED_CLASS) { firDiagnostic ->
        MissingBranchForNonAbstractSealedClassImpl(
            firDiagnostic.a.map { whenMissingCase ->
                whenMissingCase.toKaWhenMissingCase()
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_CLASS_DEPRECATED) { firDiagnostic ->
        InlineClassDeprecatedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions87() {
    add(FirWebCommonErrors.NATIVE_ANNOTATIONS_ALLOWED_ONLY_ON_MEMBER_FUN) { firDiagnostic ->
        NativeAnnotationsAllowedOnlyOnMemberFunImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATED_PROPERTY_INSIDE_VALUE_CLASS) { firDiagnostic ->
        DelegatedPropertyInsideValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DESTRUCTURING_SHORT_FORM_OF_NON_DATA_CLASS) { firDiagnostic ->
        DestructuringShortFormOfNonDataClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAL_REASSIGNMENT) { firDiagnostic ->
        ValReassignmentImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_CALL_OF_CONVERSION_METHOD) { firDiagnostic ->
        RedundantCallOfConversionMethodImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JSCODE_ARGUMENT_NON_CONST_EXPRESSION) { firDiagnostic ->
        JscodeArgumentNonConstExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.REDUNDANT_SWIFT_REFINEMENT) { firDiagnostic ->
        RedundantSwiftRefinementImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JS_NAME_ON_CONSTRUCTOR) { firDiagnostic ->
        JsNameOnConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions88() {
    add(FirErrors.ESCAPING_CAPTURED_VARIABLE) { firDiagnostic ->
        EscapingCapturedVariableImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PARENTHESIZED_PACKAGE_QUALIFIER.errorFactory) { firDiagnostic ->
        ParenthesizedPackageQualifierErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNRESOLVED_COLLECTION_LITERAL) { firDiagnostic ->
        UnresolvedCollectionLiteralImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_TARGET_PROPERTY_IMMUTABLE) { firDiagnostic ->
        InapplicableTargetPropertyImmutableImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED) { firDiagnostic ->
        MustBeInitializedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_TYPE_PARAMETER_VARIANCE) { firDiagnostic ->
        ExpectActualIncompatibleTypeParameterVarianceImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSAFE_INFIX_CALL) { firDiagnostic ->
        UnsafeInfixCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b.source!!.psi as KtExpression,
            firDiagnostic.c,
            firDiagnostic.d?.source?.psi as? KtExpression,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INVALID_CHARACTERS_NATIVE_ERROR) { firDiagnostic ->
        InvalidCharactersNativeErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions89() {
    add(FirErrors.VAL_OR_VAR_ON_SECONDARY_CONSTRUCTOR_PARAMETER) { firDiagnostic ->
        ValOrVarOnSecondaryConstructorParameterImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_ANNOTATION_TARGET_WARNING) { firDiagnostic ->
        WrongAnnotationTargetWarningImpl(
            firDiagnostic.a,
            firDiagnostic.b.mapNotNull { kotlinTarget ->
                kotlinTarget.toClosestKaAnnotationTarget()
            }.distinct(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_CANDIDATE) { firDiagnostic ->
        InapplicableCandidateImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_VARARG_SPREAD) { firDiagnostic ->
        NonVarargSpreadImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSUPPORTED_ARRAY_OF_NOTHING_IN_CLASS_LITERAL_LHS) { firDiagnostic ->
        UnsupportedArrayOfNothingInClassLiteralLhsImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPE_ALIAS_WITH_USE_SITE_VARIANCE) { firDiagnostic ->
        ActualTypeAliasWithUseSiteVarianceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_NESTED_TYPE_ALIAS) { firDiagnostic ->
        ExpectActualIncompatibleNestedTypeAliasImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_COMPANION_BLOCK) { firDiagnostic ->
        IllegalCompanionBlockImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SUSPENSION_POINT_INSIDE_CRITICAL_SECTION) { firDiagnostic ->
        SuspensionPointInsideCriticalSectionImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions90() {
    add(FirErrors.INCONSISTENT_TYPE_PARAMETER_VALUES) { firDiagnostic ->
        InconsistentTypeParameterValuesImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_INTERNAL_PUBLISHED_API) { firDiagnostic ->
        NonInternalPublishedApiImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_MODIFIER_CONTAINING_DECLARATION) { firDiagnostic ->
        DeprecatedModifierContainingDeclarationImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER) { firDiagnostic ->
        BoundsNotAllowedIfBoundedByTypeParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_NULLABLE) { firDiagnostic ->
        RedundantNullableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CLASS_LITERAL_LHS_NOT_A_CLASS_WARNING) { firDiagnostic ->
        ClassLiteralLhsNotAClassWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_FUNCTION_WITH_BODY) { firDiagnostic ->
        AbstractFunctionWithBodyImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_RETURN_TYPE) { firDiagnostic ->
        ExpectActualIncompatibleReturnTypeImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERRED_INVISIBLE_WHEN_TYPE_WARNING) { firDiagnostic ->
        InferredInvisibleWhenTypeWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions91() {
    add(FirErrors.SINGLETON_IN_SUPERTYPE) { firDiagnostic ->
        SingletonInSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SEALED_SUPERTYPE_IN_LOCAL_CLASS) { firDiagnostic ->
        SealedSupertypeInLocalClassImpl(
            firDiagnostic.a,
            firDiagnostic.b.toKaClassKind(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_ANNOTATION_TARGET) { firDiagnostic ->
        WrongAnnotationTargetImpl(
            firDiagnostic.a,
            firDiagnostic.b.mapNotNull { kotlinTarget ->
                kotlinTarget.toClosestKaAnnotationTarget()
            }.distinct(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_EXPLICIT_VISIBILITY_IN_API_MODE_WARNING) { firDiagnostic ->
        NoExplicitVisibilityInApiModeWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.JVM_INLINE_WITHOUT_VALUE_CLASS) { firDiagnostic ->
        JvmInlineWithoutValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_LOCAL_RETURN_NOT_ALLOWED) { firDiagnostic ->
        NonLocalReturnNotAllowedImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions92() {
    add(FirErrors.VARIABLE_EXPECTED) { firDiagnostic ->
        VariableExpectedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PARENTHESIZED_PACKAGE_QUALIFIER.warningFactory) { firDiagnostic ->
        ParenthesizedPackageQualifierWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATION_ERROR) { firDiagnostic ->
        DeprecationErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXTENDING_AN_ANNOTATION_CLASS.errorFactory) { firDiagnostic ->
        ExtendingAnAnnotationClassErrorImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_EXTENSION_FUNCTION_TYPE) { firDiagnostic ->
        WrongExtensionFunctionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_EMPTY_CONSTRUCTOR) { firDiagnostic ->
        ValueClassEmptyConstructorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUNCTION_DECLARATION_WITH_NO_NAME) { firDiagnostic ->
        FunctionDeclarationWithNoNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNDERSCORE_IS_RESERVED) { firDiagnostic ->
        UnderscoreIsReservedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NON_EXPORTABLE_TYPE_IN_SYNTHETIC_COPY_WITHOUT_CONSISTENT_VISIBILITY) { firDiagnostic ->
        NonExportableTypeInSyntheticCopyWithoutConsistentVisibilityImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.MUST_NOT_HAVE_EXTENSION_RECEIVER) { firDiagnostic ->
        MustNotHaveExtensionReceiverImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions93() {
    add(FirErrors.OPT_IN_CAN_ONLY_BE_USED_AS_ANNOTATION) { firDiagnostic ->
        OptInCanOnlyBeUsedAsAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DUPLICATE_BRANCH_CONDITION_IN_WHEN) { firDiagnostic ->
        DuplicateBranchConditionInWhenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VARIABLE_INITIALIZER_IS_REDUNDANT) { firDiagnostic ->
        VariableInitializerIsRedundantImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.USELESS_JVM_EXPOSE_BOXED) { firDiagnostic ->
        UselessJvmExposeBoxedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.OVERRIDING_VARIADIC_OBJECTIVE_C_METHODS_IS_NOT_SUPPORTED) { firDiagnostic ->
        OverridingVariadicObjectiveCMethodsIsNotSupportedImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions94() {
    add(FirErrors.NON_PRIVATE_CONSTRUCTOR_IN_ENUM) { firDiagnostic ->
        NonPrivateConstructorInEnumImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IGNORABILITY_ANNOTATIONS_WITH_CHECKER_DISABLED) { firDiagnostic ->
        IgnorabilityAnnotationsWithCheckerDisabledImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTEXT_SENSITIVE_RESOLUTION_AMBIGUITY) { firDiagnostic ->
        ContextSensitiveResolutionAmbiguityImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_QUALIFIER_IN_LHS_OF_CALLABLE_REFERENCE_TO_STATIC.warningFactory) { firDiagnostic ->
        InvalidQualifierInLhsOfCallableReferenceToStaticWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INNER_CLASS_OF_GENERIC_THROWABLE_SUBCLASS) { firDiagnostic ->
        InnerClassOfGenericThrowableSubclassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_SET_METHOD) { firDiagnostic ->
        NoSetMethodImpl(
            firDiagnostic.a?.source?.psi as? KtExpression,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_VISIBILITY_MODIFIER) { firDiagnostic ->
        RedundantVisibilityModifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions95() {
    add(FirErrors.SECONDARY_CONSTRUCTOR_WITH_BODY_INSIDE_VALUE_CLASS) { firDiagnostic ->
        SecondaryConstructorWithBodyInsideValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_SYNTHETIC) { firDiagnostic ->
        JvmExposeBoxedCannotExposeSyntheticImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions96() {
    add(FirErrors.TYPE_MISMATCH) { firDiagnostic ->
        TypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_TYPE_IN_CLASS_LITERAL_LHS) { firDiagnostic ->
        NullableTypeInClassLiteralLhsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_IGNORABILITY_NOT_MATCH_EXPECT) { firDiagnostic ->
        ActualIgnorabilityNotMatchExpectImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaReturnValueStatus(),
            firSymbolBuilder.buildSymbol(firDiagnostic.c),
            firDiagnostic.d.toKaReturnValueStatus(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CAN_BE_REPLACED_WITH_JVM_NAME) { firDiagnostic ->
        JvmExposeBoxedCanBeReplacedWithJvmNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.VARIADIC_C_SPREAD_IS_SUPPORTED_ONLY_FOR_ARRAYOF) { firDiagnostic ->
        VariadicCSpreadIsSupportedOnlyForArrayofImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions97() {
    add(FirErrors.INNER_ON_TOP_LEVEL_SCRIPT_CLASS.errorFactory) { firDiagnostic ->
        InnerOnTopLevelScriptClassErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_BOUND_MISMATCH_ON_INHERITANCE) { firDiagnostic ->
        EqualityBoundMismatchOnInheritanceImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.JVM_INLINE_WITHOUT_VALUE_CLASS_WARNING) { firDiagnostic ->
        JvmInlineWithoutValueClassWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONFLICTING_UPPER_BOUNDS) { firDiagnostic ->
        ConflictingUpperBoundsImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETERS_NOT_ALLOWED) { firDiagnostic ->
        TypeParametersNotAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_FUN_INTERFACE_MODIFIER) { firDiagnostic ->
        ExpectActualIncompatibleFunInterfaceModifierImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MODIFIER_FORM_FOR_NON_BUILT_IN_SUSPEND_FUN_ERROR) { firDiagnostic ->
        ModifierFormForNonBuiltInSuspendFunErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions98() {
    add(FirErrors.UNRESOLVED_IMPORT) { firDiagnostic ->
        UnresolvedImportImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_TARGET_PROPERTY_HAS_NO_DELEGATE) { firDiagnostic ->
        InapplicableTargetPropertyHasNoDelegateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_ON_VAR_IN_MODULE_FILE.warningFactory) { firDiagnostic ->
        JsModuleProhibitedOnVarInModuleFileWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.GENERIC_QUALIFIER_ON_CONSTRUCTOR_CALL.warningFactory) { firDiagnostic ->
        GenericQualifierOnConstructorCallWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CALLABLE_REFERENCE_LHS_NOT_A_CLASS) { firDiagnostic ->
        CallableReferenceLhsNotAClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_FIELD_MUST_BE_INITIALIZED) { firDiagnostic ->
        ExplicitFieldMustBeInitializedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_SETTER_RETURN_TYPE) { firDiagnostic ->
        WrongSetterReturnTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_ACCESS_TO_ENUM_ENTRY_COMPANION_PROPERTY) { firDiagnostic ->
        DeprecatedAccessToEnumEntryCompanionPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions99() {
    add(FirErrors.INCORRECT_CHARACTER_LITERAL) { firDiagnostic ->
        IncorrectCharacterLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_MARKER_ON_WRONG_TARGET) { firDiagnostic ->
        OptInMarkerOnWrongTargetImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_EXPLICIT_RETURN_TYPE_IN_API_MODE_WARNING) { firDiagnostic ->
        NoExplicitReturnTypeInApiModeWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RESERVED_MEMBER_INSIDE_VALUE_CLASS) { firDiagnostic ->
        ReservedMemberInsideValueClassImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPANSIVE_INHERITANCE) { firDiagnostic ->
        ExpansiveInheritanceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_WARNING) { firDiagnostic ->
        ImpossibleIsCheckWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_NON_OPTIONAL) { firDiagnostic ->
        InvalidVersioningOnNonOptionalImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REPEATABLE_CONTAINER_MUST_HAVE_VALUE_ARRAY_ERROR) { firDiagnostic ->
        RepeatableContainerMustHaveValueArrayErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions100() {
    add(FirErrors.INVISIBLE_SETTER) { firDiagnostic ->
        InvisibleSetterImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic.b.asKaSymbolVisibility,
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPERTYPE_INITIALIZED_IN_EXPECTED_CLASS) { firDiagnostic ->
        SupertypeInitializedInExpectedClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPRESSION_EXPECTED_PACKAGE_FOUND) { firDiagnostic ->
        ExpressionExpectedPackageFoundImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INNER_JVM_RECORD) { firDiagnostic ->
        InnerJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.EXPOSED_NOT_EXPORTED_SUPER_INTERFACE.errorFactory) { firDiagnostic ->
        ExposedNotExportedSuperInterfaceErrorImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_OBJC_OVERRIDE) { firDiagnostic ->
        InapplicableObjcOverrideImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions101() {
    add(FirErrors.AMBIGUOUS_COLLECTION_LITERAL) { firDiagnostic ->
        AmbiguousCollectionLiteralImpl(
            firDiagnostic.a.map { firRegularClassSymbol ->
                firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firRegularClassSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPERTYPE_INITIALIZED_IN_INTERFACE) { firDiagnostic ->
        SupertypeInitializedInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_FUNCTION_SOURCE_WITH_DEFAULT_ARGUMENTS_NOT_FOUND) { firDiagnostic ->
        ExpectedFunctionSourceWithDefaultArgumentsNotFoundImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_REFINEMENT_ANNOTATION_MISSING) { firDiagnostic ->
        ExpectRefinementAnnotationMissingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCOMPATIBLE_ENUM_COMPARISON_ERROR) { firDiagnostic ->
        IncompatibleEnumComparisonErrorImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.FIELD_IN_JVM_RECORD) { firDiagnostic ->
        FieldInJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions102() {
    add(FirErrors.UNRESOLVED_REFERENCE) { firDiagnostic ->
        UnresolvedReferenceImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic.c?.let { firSymbolBuilder.typeBuilder.buildKtType(it.type) },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NAME_ON_ACCESSOR_AND_PROPERTY) { firDiagnostic ->
        JsNameOnAccessorAndPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_MODULE_PROHIBITED_ON_NON_EXTERNAL) { firDiagnostic ->
        JsModuleProhibitedOnNonExternalImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NESTED_JS_MODULE_PROHIBITED) { firDiagnostic ->
        NestedJsModuleProhibitedImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_FUNCTION_TYPE_KIND) { firDiagnostic ->
        AmbiguousFunctionTypeKindImpl(
            firDiagnostic.a.map { functionTypeKind ->
                KaFirFunctionTypeFamily(functionTypeKind)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED) { firDiagnostic ->
        UpperBoundViolatedImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REIFIED_TYPE_PARAMETER_ON_ALIAS.errorFactory) { firDiagnostic ->
        ReifiedTypeParameterOnAliasErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCORRECT_RIGHT_COMPONENT_OF_INTERSECTION) { firDiagnostic ->
        IncorrectRightComponentOfIntersectionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNINITIALIZED_PARAMETER) { firDiagnostic ->
        UninitializedParameterImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_SUPPORTED_INLINE_PARAMETER_IN_INLINE_PARAMETER_DEFAULT_VALUE) { firDiagnostic ->
        NotSupportedInlineParameterInInlineParameterDefaultValueImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERLOADS_PRIVATE) { firDiagnostic ->
        OverloadsPrivateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions103() {
    add(FirErrors.MANY_CLASSES_IN_SUPERTYPE_LIST) { firDiagnostic ->
        ManyClassesInSupertypeListImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CYCLE_IN_ANNOTATION_PARAMETER_ERROR) { firDiagnostic ->
        CycleInAnnotationParameterErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION.warningFactory) { firDiagnostic ->
        InferredTypeVariableIntoEmptyIntersectionWarningImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCORRECT_LEFT_COMPONENT_OF_INTERSECTION) { firDiagnostic ->
        IncorrectLeftComponentOfIntersectionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_ENUM_ENTRY_WITH_BODY) { firDiagnostic ->
        ExpectedEnumEntryWithBodyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_PARAMETERS_WITH_DEFAULT_VALUES_IN_EXPECT_ACTUALIZED_BY_FAKE_OVERRIDE) { firDiagnostic ->
        ExpectActualIncompatibleParametersWithDefaultValuesInExpectActualizedByFakeOverrideImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNINITIALIZED_VARIABLE) { firDiagnostic ->
        UninitializedVariableImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_ERROR) { firDiagnostic ->
        ImpossibleIsCheckRelyingOnNullErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETER_IS_NOT_AN_EXPRESSION) { firDiagnostic ->
        TypeParameterIsNotAnExpressionImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_INLINE_PARAMETER_MODIFIER) { firDiagnostic ->
        IllegalInlineParameterModifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions104() {
    add(FirErrors.EXPRESSION_EXPECTED) { firDiagnostic ->
        ExpressionExpectedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_RECEIVER_ALLOWED) { firDiagnostic ->
        NoReceiverAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_EXPANDS_TO_ARRAY_OF_NOTHINGS) { firDiagnostic ->
        TypealiasExpandsToArrayOfNothingsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_ON_NON_LITERAL) { firDiagnostic ->
        VolatileIntrinsicCallOnNonLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INAPPLICABLE_JVM_NAME) { firDiagnostic ->
        InapplicableJvmNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_SUSPEND) { firDiagnostic ->
        JvmExposeBoxedCannotExposeSuspendImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions105() {
    add(FirErrors.JVM_INLINE_ON_VALUE_OBJECT) { firDiagnostic ->
        JvmInlineOnValueObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_NUMBER_OF_TYPE_ARGUMENTS) { firDiagnostic ->
        WrongNumberOfTypeArgumentsImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_TYPE_PARAMETER_SYNTAX) { firDiagnostic ->
        DeprecatedTypeParameterSyntaxImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPRESSION_OF_NULLABLE_TYPE_IN_CLASS_LITERAL_LHS) { firDiagnostic ->
        ExpressionOfNullableTypeInClassLiteralLhsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.UNEXHAUSTIVE_WHEN_BASED_ON_JAVA_ANNOTATIONS) { firDiagnostic ->
        UnexhaustiveWhenBasedOnJavaAnnotationsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.EXTERNAL_DECLARATION_CANNOT_BE_ABSTRACT) { firDiagnostic ->
        ExternalDeclarationCannotBeAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions106() {
    add(FirErrors.MISSING_DEPENDENCY_IN_INFERRED_TYPE_ANNOTATION.errorFactory) { firDiagnostic ->
        MissingDependencyInInferredTypeAnnotationErrorImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_ON_VALUE) { firDiagnostic ->
        VolatileOnValueImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CANNOT_EXTEND_CLASSES) { firDiagnostic ->
        ValueClassCannotExtendClassesImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MANY_INTERFACES_MEMBER_NOT_IMPLEMENTED) { firDiagnostic ->
        ManyInterfacesMemberNotImplementedImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_ON_NON_ACCESSIBLE_PROPERTY) { firDiagnostic ->
        VolatileIntrinsicCallOnNonAccessiblePropertyImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROTECTED_CONSTRUCTOR_CALL_FROM_PUBLIC_INLINE) { firDiagnostic ->
        ProtectedConstructorCallFromPublicInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.STRICTFP_ON_CLASS) { firDiagnostic ->
        StrictfpOnClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SPREAD_ON_SIGNATURE_POLYMORPHIC_CALL_ERROR) { firDiagnostic ->
        SpreadOnSignaturePolymorphicCallErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_STATIC_ON_NON_PUBLIC_MEMBER) { firDiagnostic ->
        JsStaticOnNonPublicMemberImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_EXACT_OBJC_NAME) { firDiagnostic ->
        InapplicableExactObjcNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions107() {
    add(FirErrors.ILLEGAL_SELECTOR) { firDiagnostic ->
        IllegalSelectorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NEWER_VERSION_IN_SINCE_KOTLIN) { firDiagnostic ->
        NewerVersionInSinceKotlinImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CANNOT_BE_RECURSIVE_VIA_TYPE_PARAMETERS.errorFactory) { firDiagnostic ->
        ValueClassCannotBeRecursiveViaTypeParametersErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_WITH_EBF) { firDiagnostic ->
        ConstValWithEbfImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_SERIALIZABLE_LAMBDA_ON_INLINED_FUNCTION_LITERALS.warningFactory) { firDiagnostic ->
        JvmSerializableLambdaOnInlinedFunctionLiteralsWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NON_EXPORTABLE_TYPE) { firDiagnostic ->
        NonExportableTypeImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions108() {
    add(FirJvmErrors.INTERFACE_CANT_CALL_DEFAULT_METHOD_VIA_SUPER) { firDiagnostic ->
        InterfaceCantCallDefaultMethodViaSuperImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_EAGER_INITIALIZATION.errorFactory) { firDiagnostic ->
        InapplicableEagerInitializationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.HAS_NEXT_FUNCTION_NONE_APPLICABLE) { firDiagnostic ->
        HasNextFunctionNoneApplicableImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REPEATED_BOUND) { firDiagnostic ->
        RepeatedBoundImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_DELEGATED_PROPERTY) { firDiagnostic ->
        ExpectedDelegatedPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULL_FOR_NONNULL_TYPE) { firDiagnostic ->
        NullForNonnullTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_NULL_ASSERTION_ON_CALLABLE_REFERENCE) { firDiagnostic ->
        NotNullAssertionOnCallableReferenceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_RECEIVER_WITH_TYPE_ARGUMENTS) { firDiagnostic ->
        CompanionExtensionReceiverWithTypeArgumentsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_ON_INLINE) { firDiagnostic ->
        SynchronizedOnInlineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_FIELD_SHADOWED_BY_KOTLIN_PROPERTY) { firDiagnostic ->
        JavaFieldShadowedByKotlinPropertyImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions109() {
    add(FirErrors.UNSUPPORTED) { firDiagnostic ->
        UnsupportedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EMPTY_CHARACTER_LITERAL) { firDiagnostic ->
        EmptyCharacterLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_VAL_OVERRIDDEN_BY_VAL) { firDiagnostic ->
        LateinitValOverriddenByValImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CALLABLE_REFERENCE_TO_LESS_VISIBLE_DECLARATION_IN_INLINE.errorFactory) { firDiagnostic ->
        CallableReferenceToLessVisibleDeclarationInInlineErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaSymbolVisibility(),
            firDiagnostic.c.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SUBCLASS_CANT_CALL_COMPANION_PROTECTED_NON_STATIC_WARNING) { firDiagnostic ->
        SubclassCantCallCompanionProtectedNonStaticWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_SAM_INTERFACE_CONSTRUCTOR_REFERENCE) { firDiagnostic ->
        JavaSamInterfaceConstructorReferenceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirSyntaxErrors.SYNTAX) { firDiagnostic ->
        SyntaxImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions110() {
    add(FirErrors.ANNOTATIONS_ON_BLOCK_LEVEL_EXPRESSION_ON_THE_SAME_LINE) { firDiagnostic ->
        AnnotationsOnBlockLevelExpressionOnTheSameLineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCONSISTENT_TYPE_PARAMETERS_IN_OF_OVERLOADS) { firDiagnostic ->
        InconsistentTypeParametersInOfOverloadsImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_ARGUMENTS_NOT_ALLOWED_IN_PACKAGE_QUALIFIER_WARNING) { firDiagnostic ->
        TypeArgumentsNotAllowedInPackageQualifierWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_PROPERTY_SETTER_VISIBILITY) { firDiagnostic ->
        ExpectActualIncompatiblePropertySetterVisibilityImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_SUPERTYPES) { firDiagnostic ->
        ExpectActualIncompatibleSupertypesImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ELSE_MISPLACED_IN_WHEN) { firDiagnostic ->
        ElseMisplacedInWhenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONSTRUCTOR_OR_SUPERTYPE_ON_TYPEALIAS_WITH_TYPE_PROJECTION.errorFactory) { firDiagnostic ->
        ConstructorOrSupertypeOnTypealiasWithTypeProjectionErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_REQUIRES_NAME) { firDiagnostic ->
        JvmExposeBoxedRequiresNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASI_EXTERNAL_FUNCTION_WITHOUT_IMPORT) { firDiagnostic ->
        WasiExternalFunctionWithoutImportImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions111() {
    add(FirErrors.INFERRED_INVISIBLE_REIFIED_TYPE_ARGUMENT_WARNING) { firDiagnostic ->
        InferredInvisibleReifiedTypeArgumentWarningImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_FINAL_MEMBER_IN_OBJECT) { firDiagnostic ->
        NonFinalMemberInObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_WITH_DELEGATE) { firDiagnostic ->
        ConstValWithDelegateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_ELVIS_LEFT_IS_NULL) { firDiagnostic ->
        UselessElvisLeftIsNullImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_CAST) { firDiagnostic ->
        UselessCastImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONFUSING_BRANCH_CONDITION_ERROR) { firDiagnostic ->
        ConfusingBranchConditionErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_IN_FUNCTION_WITH_EXPRESSION_BODY_AND_IMPLICIT_TYPE) { firDiagnostic ->
        ReturnInFunctionWithExpressionBodyAndImplicitTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NON_EXTERNAL_DECLARATION_IN_INAPPROPRIATE_FILE) { firDiagnostic ->
        NonExternalDeclarationInInappropriateFileImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions112() {
    add(FirErrors.ACTUAL_MISSING) { firDiagnostic ->
        ActualMissingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EMPTY_RANGE) { firDiagnostic ->
        EmptyRangeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MODIFIER_FORM_FOR_NON_BUILT_IN_SUSPEND) { firDiagnostic ->
        ModifierFormForNonBuiltInSuspendImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.TYPE_MISMATCH_BASED_ON_JAVA_ANNOTATIONS) { firDiagnostic ->
        TypeMismatchBasedOnJavaAnnotationsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions113() {
    add(FirErrors.UNSIGNED_LITERAL_WITHOUT_DECLARATIONS_ON_CLASSPATH) { firDiagnostic ->
        UnsignedLiteralWithoutDeclarationsOnClasspathImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_ARGUMENTS_NOT_ALLOWED) { firDiagnostic ->
        TypeArgumentsNotAllowedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CONSTRUCTOR_DOES_NOT_OVERRIDE_ANY_SUPER_CONSTRUCTOR) { firDiagnostic ->
        ConstructorDoesNotOverrideAnySuperConstructorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions114() {
    add(FirErrors.INAPPLICABLE_ALL_TARGET) { firDiagnostic ->
        InapplicableAllTargetImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.JS_QUALIFIER_PROHIBITED_ON_NON_TOP_LEVEL.errorFactory) { firDiagnostic ->
        JsQualifierProhibitedOnNonTopLevelErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_ARGUMENT_ON_TYPED_VALUE_CLASS_EQUALS) { firDiagnostic ->
        TypeArgumentOnTypedValueClassEqualsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NAMED_ARGUMENTS_NOT_ALLOWED) { firDiagnostic ->
        NamedArgumentsNotAllowedImpl(
            firDiagnostic.a.toKaForbiddenNamedArgumentsTarget(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_CHANGE_ACCESS_PRIVILEGE) { firDiagnostic ->
        CannotChangeAccessPrivilegeImpl(
            firDiagnostic.a.asKaSymbolVisibility,
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIVATE_SETTER_FOR_OPEN_PROPERTY) { firDiagnostic ->
        PrivateSetterForOpenPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ERROR_SUPERTYPE) { firDiagnostic ->
        NonErrorSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.MISSING_EXCEPTION_IN_THROWS_ON_SUSPEND) { firDiagnostic ->
        MissingExceptionInThrowsOnSuspendImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions115() {
    add(FirErrors.UNSUPPORTED_SEALED_FUN_INTERFACE) { firDiagnostic ->
        UnsupportedSealedFunInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NAME_PROHIBITED_FOR_EXTENSION_PROPERTY) { firDiagnostic ->
        JsNameProhibitedForExtensionPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PARAMETER_NAME_CHANGED_ON_OVERRIDE) { firDiagnostic ->
        ParameterNameChangedOnOverrideImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_IN_INLINE_FUNCTION) { firDiagnostic ->
        VolatileIntrinsicCallInInlineFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_RELYING_ON_NULL_DEPRECATION.errorFactory) { firDiagnostic ->
        ImpossibleIsCheckRelyingOnNullDeprecationErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_PUBLIC_DATA_COPY_CALL_FROM_PUBLIC_INLINE.warningFactory) { firDiagnostic ->
        NonPublicDataCopyCallFromPublicInlineWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ERROR_CLASS_HAS_SUPERTYPE) { firDiagnostic ->
        ErrorClassHasSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions116() {
    add(FirErrors.OPT_IN_OVERRIDE_ERROR) { firDiagnostic ->
        OptInOverrideErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNING_SINGLE_ELEMENT_TO_VARARG_IN_NAMED_FORM_ANNOTATION.errorFactory) { firDiagnostic ->
        AssigningSingleElementToVarargInNamedFormAnnotationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REIFIED_TYPE_FORBIDDEN_SUBSTITUTION) { firDiagnostic ->
        ReifiedTypeForbiddenSubstitutionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERRED_INVISIBLE_VARARG_TYPE_ARGUMENT_WARNING) { firDiagnostic ->
        InferredInvisibleVarargTypeArgumentWarningImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.buildSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_OR_BE_ABSTRACT_WARNING) { firDiagnostic ->
        MustBeInitializedOrBeAbstractWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.DANGEROUS_CHARACTERS) { firDiagnostic ->
        DangerousCharactersImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NON_CONSUMABLE_EXPORTED_IDENTIFIER) { firDiagnostic ->
        NonConsumableExportedIdentifierImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions117() {
    add(FirErrors.INAPPLICABLE_OPERATOR_MODIFIER_WARNING) { firDiagnostic ->
        InapplicableOperatorModifierWarningImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SEALED_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER) { firDiagnostic ->
        SealedValueClassConstructorPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TOO_MANY_ARGUMENTS) { firDiagnostic ->
        TooManyArgumentsImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RECURSION_IN_IMPLICIT_TYPES) { firDiagnostic ->
        RecursionInImplicitTypesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETERS_IN_ANONYMOUS_OBJECT) { firDiagnostic ->
        TypeParametersInAnonymousObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_REFINEMENT_ANNOTATION_WRONG_TARGET) { firDiagnostic ->
        ExpectRefinementAnnotationWrongTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_ACCESS_TO_ENTRIES_PROPERTY) { firDiagnostic ->
        DeprecatedAccessToEntriesPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_FINAL_RICH_ERROR_CLASS) { firDiagnostic ->
        NonFinalRichErrorClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.ASSOCIATED_OBJECT_INVALID_BINDING) { firDiagnostic ->
        AssociatedObjectInvalidBindingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions118() {
    add(FirErrors.CLASS_INHERITS_JAVA_SEALED_CLASS) { firDiagnostic ->
        ClassInheritsJavaSealedClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SEALED_WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER) { firDiagnostic ->
        SealedWillBecomeValueClassConstructorPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_QUALIFIER_IN_LHS_OF_CALLABLE_REFERENCE_TO_STATIC.errorFactory) { firDiagnostic ->
        InvalidQualifierInLhsOfCallableReferenceToStaticErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETER_IN_CATCH_CLAUSE) { firDiagnostic ->
        TypeParameterInCatchClauseImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_AND_ACTUAL_IN_THE_SAME_MODULE) { firDiagnostic ->
        ExpectAndActualInTheSameModuleImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_CHECK_FOR_ERASED) { firDiagnostic ->
        CannotCheckForErasedImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_FORBIDDEN_CLASS_REFERENCE) { firDiagnostic ->
        JsNoRuntimeForbiddenClassReferenceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.VARIADIC_FUNCTION_POINTERS_ARE_NOT_SUPPORTED) { firDiagnostic ->
        VariadicFunctionPointersAreNotSupportedImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_IMPORT_EXPORT_UNSUPPORTED_RETURN_TYPE) { firDiagnostic ->
        WasmImportExportUnsupportedReturnTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions119() {
    add(FirErrors.ILLEGAL_ESCAPE) { firDiagnostic ->
        IllegalEscapeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPERTYPE_NOT_A_CLASS_OR_INTERFACE) { firDiagnostic ->
        SupertypeNotAClassOrInterfaceImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_CLASS_CONSTRUCTOR_CALL) { firDiagnostic ->
        AnnotationClassConstructorCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NAMED_PARAMETER_NOT_FOUND) { firDiagnostic ->
        NamedParameterNotFoundImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_INITIALIZER_IN_INTERFACE) { firDiagnostic ->
        PropertyInitializerInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXTENSION_PROPERTY_WITH_BACKING_FIELD) { firDiagnostic ->
        ExtensionPropertyWithBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_FUNCTION_MODIFIERS_NOT_SUBSET) { firDiagnostic ->
        ExpectActualIncompatibleFunctionModifiersNotSubsetImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_ENUM_ENTRIES) { firDiagnostic ->
        ExpectActualIncompatibleEnumEntriesImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions120() {
    add(FirErrors.MISSING_STDLIB_CLASS) { firDiagnostic ->
        MissingStdlibClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INNER_CLASS_CONSTRUCTOR_NO_RECEIVER) { firDiagnostic ->
        InnerClassConstructorNoReceiverImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.AMBIGUOUS_ALTERED_ASSIGN) { firDiagnostic ->
        AmbiguousAlteredAssignImpl(
            firDiagnostic.a.map { string ->
                string
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_ON_DELEGATE) { firDiagnostic ->
        VolatileOnDelegateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OF_OVERLOADS_IN_BLOCK_AND_OBJECT) { firDiagnostic ->
        OfOverloadsInBlockAndObjectImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_INFER_PARAMETER_TYPE) { firDiagnostic ->
        CannotInferParameterTypeImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATED_PROPERTY_IN_INTERFACE) { firDiagnostic ->
        DelegatedPropertyInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_NOT_APPLICABLE) { firDiagnostic ->
        EqualityNotApplicableImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTEXT_PARAMETER_MUST_BE_NOINLINE) { firDiagnostic ->
        ContextParameterMustBeNoinlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_SHARED_IMMUTABLE_TOP_LEVEL) { firDiagnostic ->
        InapplicableSharedImmutableTopLevelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.MISSING_EXACT_OBJC_NAME) { firDiagnostic ->
        MissingExactObjcNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions121() {
    add(FirErrors.DESERIALIZATION_ERROR) { firDiagnostic ->
        DeserializationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_IMPLICIT_DEFAULT_CONSTRUCTOR_ON_EXPECT_CLASS) { firDiagnostic ->
        NoImplicitDefaultConstructorOnExpectClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_TO_INHERITANCE_ERROR) { firDiagnostic ->
        OptInToInheritanceErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REIFIED_TYPE_PARAMETER_NO_INLINE) { firDiagnostic ->
        ReifiedTypeParameterNoInlineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSUPPORTED_CLASS_LITERALS_WITH_EMPTY_LHS) { firDiagnostic ->
        UnsupportedClassLiteralsWithEmptyLhsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNNAMED_PROPERTY_WITH_IMPLICIT_IGNORABLE_TYPE) { firDiagnostic ->
        UnnamedPropertyWithImplicitIgnorableTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.LOCAL_JVM_RECORD) { firDiagnostic ->
        LocalJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.VARIADIC_OBJC_SPREAD_IS_SUPPORTED_ONLY_FOR_ARRAYOF) { firDiagnostic ->
        VariadicObjcSpreadIsSupportedOnlyForArrayofImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_EXPORT_UNSUPPORTED_FUNCTION_KIND) { firDiagnostic ->
        WasmExportUnsupportedFunctionKindImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions122() {
    add(FirErrors.MISSING_DEPENDENCY_CLASS_IN_EXPRESSION_TYPE) { firDiagnostic ->
        MissingDependencyClassInExpressionTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_WITHOUT_ARGUMENTS) { firDiagnostic ->
        OptInWithoutArgumentsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCONSISTENT_PARAMETER_TYPES_IN_OF_OVERLOADS) { firDiagnostic ->
        InconsistentParameterTypesInOfOverloadsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CYCLIC_GENERIC_UPPER_BOUND) { firDiagnostic ->
        CyclicGenericUpperBoundImpl(
            firDiagnostic.a.map { firTypeParameterSymbol ->
                firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firTypeParameterSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_MEMBER_FUNCTION_NO_BODY) { firDiagnostic ->
        NonMemberFunctionNoBodyImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER) { firDiagnostic ->
        ExpectedClassConstructorPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_VISIBILITY) { firDiagnostic ->
        ExpectActualIncompatibleVisibilityImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_IS_CHECK) { firDiagnostic ->
        UselessIsCheckImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions123() {
    add(FirErrors.VAR_PROPERTY_WITH_EXPLICIT_BACKING_FIELD) { firDiagnostic ->
        VarPropertyWithExplicitBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_FUNCTION_MODIFIERS_DIFFERENT) { firDiagnostic ->
        ExpectActualIncompatibleFunctionModifiersDifferentImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_RECEIVER_OR_CONTEXT_PARAMETER_POSITION) { firDiagnostic ->
        InvalidVersioningOnReceiverOrContextParameterPositionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REPEATABLE_CONTAINER_HAS_SHORTER_RETENTION_ERROR) { firDiagnostic ->
        RepeatableContainerHasShorterRetentionErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.REPEATABLE_CONTAINER_TARGET_SET_NOT_A_SUBSET_ERROR) { firDiagnostic ->
        RepeatableContainerTargetSetNotASubsetErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.EXTENSION_FUNCTION_IN_EXTERNAL_DECLARATION) { firDiagnostic ->
        ExtensionFunctionInExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CALLABLE_REFERENCES_TO_VARIADIC_C_FUNCTIONS_ARE_NOT_SUPPORTED) { firDiagnostic ->
        CallableReferencesToVariadicCFunctionsAreNotSupportedImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions124() {
    add(FirErrors.CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS) { firDiagnostic ->
        CreatingAnInstanceOfAbstractClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED_IN_TYPEALIAS_EXPANSION) { firDiagnostic ->
        UpperBoundViolatedInTypealiasExpansionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_WARNING) { firDiagnostic ->
        MustBeInitializedWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_BLOCK_MEMBER_EXTENSION) { firDiagnostic ->
        CompanionBlockMemberExtensionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_BE_THE_SAME) { firDiagnostic ->
        JvmExposeBoxedCannotBeTheSameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.TYPE_MISMATCH_WHEN_FLEXIBILITY_CHANGES) { firDiagnostic ->
        TypeMismatchWhenFlexibilityChangesImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_IN_ANNOTATION.warningFactory) { firDiagnostic ->
        SynchronizedInAnnotationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.TWO_OR_LESS_PARAMETERS_ARE_SUPPORTED_HERE) { firDiagnostic ->
        TwoOrLessParametersAreSupportedHereImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions125() {
    add(FirErrors.UNRESOLVED_LABEL) { firDiagnostic ->
        UnresolvedLabelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCONSISTENT_TYPE_PARAMETER_BOUNDS) { firDiagnostic ->
        InconsistentTypeParameterBoundsImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_SINCE_KOTLIN_WITHOUT_DEPRECATED) { firDiagnostic ->
        DeprecatedSinceKotlinWithoutDeprecatedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_CLASS_CANNOT_EXTEND_IDENTITY_CLASSES) { firDiagnostic ->
        WillBecomeValueClassCannotExtendIdentityClassesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ARGUMENT_PASSED_TWICE) { firDiagnostic ->
        ArgumentPassedTwiceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_ARGUMENTS_NOT_ALLOWED_WARNING) { firDiagnostic ->
        TypeArgumentsNotAllowedWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_MEMBER_NOT_IMPLEMENTED) { firDiagnostic ->
        AbstractMemberNotImplementedImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPILER_PLUGIN_REDECLARATION) { firDiagnostic ->
        CompilerPluginRedeclarationImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions126() {
    add(FirErrors.MISSING_DEPENDENCY_SUPERCLASS) { firDiagnostic ->
        MissingDependencySuperclassImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONSTRUCTOR_IN_INTERFACE) { firDiagnostic ->
        ConstructorInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_SUPER_INTERFACE) { firDiagnostic ->
        ExposedSuperInterfaceImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTEXTUAL_OVERLOAD_SHADOWED) { firDiagnostic ->
        ContextualOverloadShadowedImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANONYMOUS_FUNCTION_PARAMETER_WITH_DEFAULT_VALUE) { firDiagnostic ->
        AnonymousFunctionParameterWithDefaultValueImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPEALIAS_TO_NON_ERROR) { firDiagnostic ->
        ActualTypealiasToNonErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions127() {
    add(FirErrors.INHERITED_INTERSECTION_EQUALITY_BOUND) { firDiagnostic ->
        InheritedIntersectionEqualityBoundImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_TO_INHERITANCE) { firDiagnostic ->
        OptInToInheritanceImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_LATEINIT_MODIFIER) { firDiagnostic ->
        InapplicableLateinitModifierImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_EXPLICIT_RETURN_TYPE_IN_API_MODE) { firDiagnostic ->
        NoExplicitReturnTypeInApiModeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPTIONAL_DECLARATION_USAGE_IN_NON_COMMON_SOURCE) { firDiagnostic ->
        OptionalDeclarationUsageInNonCommonSourceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSAFE_IMPLICIT_INVOKE_CALL) { firDiagnostic ->
        UnsafeImplicitInvokeCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions128() {
    add(FirErrors.NO_VALUE_FOR_PARAMETER) { firDiagnostic ->
        NoValueForParameterImpl(
            firDiagnostic.a,
            firDiagnostic.b?.let { firSymbolBuilder.typeBuilder.buildKtType(it) },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPILER_REQUIRED_ANNOTATION_AMBIGUITY) { firDiagnostic ->
        CompilerRequiredAnnotationAmbiguityImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FINITE_BOUNDS_VIOLATION_IN_JAVA) { firDiagnostic ->
        FiniteBoundsViolationInJavaImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SMARTCAST_IMPOSSIBLE_ON_IMPLICIT_INVOKE_RECEIVER) { firDiagnostic ->
        SmartcastImpossibleOnImplicitInvokeReceiverImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b.source!!.psi as KtExpression,
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_OVERRIDE_INVISIBLE_MEMBER) { firDiagnostic ->
        CannotOverrideInvisibleMemberImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNINITIALIZED_ENUM_COMPANION) { firDiagnostic ->
        UninitializedEnumCompanionImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions129() {
    add(FirErrors.NO_THIS) { firDiagnostic ->
        NoThisImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_BOUND_MISMATCH_BY_DELEGATION) { firDiagnostic ->
        EqualityBoundMismatchByDelegationImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_TYPE_PARAMETER_BOUND) { firDiagnostic ->
        ExposedTypeParameterBoundImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_SPREAD_OPERATOR_IN_NAMED_FORM_IN_FUNCTION) { firDiagnostic ->
        RedundantSpreadOperatorInNamedFormInFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETER_AS_REIFIED_DEPRECATION_WARNING) { firDiagnostic ->
        TypeParameterAsReifiedDeprecationWarningImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CAPTURED_MEMBER_VAL_INITIALIZATION) { firDiagnostic ->
        CapturedMemberValInitializationImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER) { firDiagnostic ->
        ExternalClassConstructorPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WRONG_JS_INTEROP_TYPE) { firDiagnostic ->
        WrongJsInteropTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions130() {
    add(FirErrors.SUPERTYPE_IS_EXTENSION_OR_CONTEXT_FUNCTION_TYPE) { firDiagnostic ->
        SupertypeIsExtensionOrContextFunctionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_SYMBOL_PROHIBITED_FOR_OVERRIDE) { firDiagnostic ->
        JsSymbolProhibitedForOverrideImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_MARKER_WITH_WRONG_TARGET) { firDiagnostic ->
        OptInMarkerWithWrongTargetImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFIX_MODIFIER_REQUIRED) { firDiagnostic ->
        InfixModifierRequiredImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_NOT_APPLICABLE) { firDiagnostic ->
        WillBecomeValueNotApplicableImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCORRECT_TYPE_PARAMETER_OF_PROPERTY) { firDiagnostic ->
        IncorrectTypeParameterOfPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WRONG_GETTER_RETURN_TYPE) { firDiagnostic ->
        WrongGetterReturnTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NAME_BASED_DESTRUCTURING_UNDERSCORE_WITHOUT_RENAMING) { firDiagnostic ->
        NameBasedDestructuringUnderscoreWithoutRenamingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FORBIDDEN_IDENTITY_EQUALS_WARNING) { firDiagnostic ->
        ForbiddenIdentityEqualsWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions131() {
    add(FirErrors.SUPER_IS_NOT_AN_EXPRESSION) { firDiagnostic ->
        SuperIsNotAnExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_ARGUMENTS_REDUNDANT_IN_SUPER_QUALIFIER) { firDiagnostic ->
        TypeArgumentsRedundantInSuperQualifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_ANNOTATION_PARAMETER) { firDiagnostic ->
        VarAnnotationParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_TARGET_ON_PROPERTY_WARNING) { firDiagnostic ->
        InapplicableTargetOnPropertyWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCOMPATIBLE_MODIFIERS) { firDiagnostic ->
        IncompatibleModifiersImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_PROJECTION_IN_TYPEALIAS_EXPANSION) { firDiagnostic ->
        IllegalProjectionInTypealiasExpansionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BUILDER_INFERENCE_STUB_RECEIVER) { firDiagnostic ->
        BuilderInferenceStubReceiverImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_RECEIVER_IS_TYPE_PARAMETER) { firDiagnostic ->
        CompanionExtensionReceiverIsTypeParameterImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.FUNCTION_DELEGATE_MEMBER_NAME_CLASH) { firDiagnostic ->
        FunctionDelegateMemberNameClashImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_BLOCK_ON_VALUE_CLASS_OR_PRIMITIVE.errorFactory) { firDiagnostic ->
        SynchronizedBlockOnValueClassOrPrimitiveErrorImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions132() {
    add(FirErrors.SEALED_CLASS_CONSTRUCTOR_CALL) { firDiagnostic ->
        SealedClassConstructorCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.KOTLIN_ACTUAL_ANNOTATION_HAS_NO_EFFECT_IN_KOTLIN) { firDiagnostic ->
        KotlinActualAnnotationHasNoEffectInKotlinImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_JS_QUALIFIER) { firDiagnostic ->
        WrongJsQualifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_MODIFIER_PAIR) { firDiagnostic ->
        DeprecatedModifierPairImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCONSISTENT_VISIBILITY_IN_OF_OVERLOADS) { firDiagnostic ->
        InconsistentVisibilityInOfOverloadsImpl(
            firDiagnostic.a.asKaSymbolVisibility,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATE_SPECIAL_FUNCTION_RETURN_TYPE_MISMATCH) { firDiagnostic ->
        DelegateSpecialFunctionReturnTypeMismatchImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_OR_BE_FINAL_WARNING) { firDiagnostic ->
        MustBeInitializedOrBeFinalWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIVATE_CONST_IN_INTERFACE) { firDiagnostic ->
        PrivateConstInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.DEPRECATED_JAVA_ANNOTATION) { firDiagnostic ->
        DeprecatedJavaAnnotationImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions133() {
    add(FirErrors.TYPE_INTERSECTION_AS_REIFIED_DEPRECATION_WARNING) { firDiagnostic ->
        TypeIntersectionAsReifiedDeprecationWarningImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic.b.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_IS_EXTENSION_OR_CONTEXT_FUNCTION_TYPE) { firDiagnostic ->
        UpperBoundIsExtensionOrContextFunctionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_WEAKEN_ACCESS_PRIVILEGE_WARNING) { firDiagnostic ->
        CannotWeakenAccessPrivilegeWarningImpl(
            firDiagnostic.a.asKaSymbolVisibility,
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_PROPERTY_WITHOUT_TYPE) { firDiagnostic ->
        AbstractPropertyWithoutTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.IMPLEMENTATION_BY_DELEGATION_WITH_DIFFERENT_GENERIC_SIGNATURE.errorFactory) { firDiagnostic ->
        ImplementationByDelegationWithDifferentGenericSignatureErrorImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NOT_YET_SUPPORTED_LOCAL_INLINE_FUNCTION) { firDiagnostic ->
        NotYetSupportedLocalInlineFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions134() {
    add(FirErrors.WRONG_NUMBER_OF_TYPE_ARGUMENTS_IN_GET_CLASS_WARNING) { firDiagnostic ->
        WrongNumberOfTypeArgumentsInGetClassWarningImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SINGLE_ANONYMOUS_FUNCTION_WITH_NAME.warningFactory) { firDiagnostic ->
        SingleAnonymousFunctionWithNameWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FOR_LOOP_OPERATOR_WILL_BECOME_ERROR) { firDiagnostic ->
        ForLoopOperatorWillBecomeErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_TYPEALIAS) { firDiagnostic ->
        ExpectedTypealiasImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNUSED_VARIABLE) { firDiagnostic ->
        UnusedVariableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_A_FUNCTION_LABEL) { firDiagnostic ->
        NotAFunctionLabelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS) { firDiagnostic ->
        ReceiverNullabilityMismatchBasedOnJavaAnnotationsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NAMED_COMPANION_IN_EXTERNAL_INTERFACE) { firDiagnostic ->
        NamedCompanionInExternalInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions135() {
    add(FirErrors.INVALID_TYPE_OF_ANNOTATION_MEMBER) { firDiagnostic ->
        InvalidTypeOfAnnotationMemberImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_TARGET_ON_PROPERTY) { firDiagnostic ->
        InapplicableTargetOnPropertyImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.RUNTIME_ANNOTATION_ON_EXTERNAL_DECLARATION) { firDiagnostic ->
        RuntimeAnnotationOnExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_VALUE_CLASS_WITHOUT_EXPLICIT_INLINE.warningFactory) { firDiagnostic ->
        InlineValueClassWithoutExplicitInlineWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATED_MEMBER_HIDES_SUPERTYPE_OVERRIDE) { firDiagnostic ->
        DelegatedMemberHidesSupertypeOverrideImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_CHARACTERS) { firDiagnostic ->
        InvalidCharactersImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOTHING_TO_INLINE) { firDiagnostic ->
        NothingToInlineImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_INLINE_PARAMETER) { firDiagnostic ->
        NullableInlineParameterImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCOMPATIBLE_CLASS) { firDiagnostic ->
        IncompatibleClassImpl(
            firDiagnostic.a,
            firDiagnostic.b.toKaIncompatibleVersionErrorData(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_NESTED_UNION_TYPE) { firDiagnostic ->
        NullableNestedUnionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MERGED_ERRORS_IN_SAFE_CALL) { firDiagnostic ->
        MergedErrorsInSafeCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NON_DATA_CLASS_JVM_RECORD) { firDiagnostic ->
        NonDataClassJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions136() {
    add(FirErrors.MISSING_VAL_ON_ANNOTATION_PARAMETER) { firDiagnostic ->
        MissingValOnAnnotationParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVISIBLE_ABSTRACT_MEMBER_FROM_SUPER_ERROR) { firDiagnostic ->
        InvisibleAbstractMemberFromSuperErrorImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions137() {
    add(FirErrors.SUPERTYPE_INITIALIZED_WITHOUT_PRIMARY_CONSTRUCTOR) { firDiagnostic ->
        SupertypeInitializedWithoutPrimaryConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_KOTLIN_VERSION_STRING_VALUE) { firDiagnostic ->
        IllegalKotlinVersionStringValueImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NAME_IS_NOT_ON_ALL_ACCESSORS) { firDiagnostic ->
        JsNameIsNotOnAllAccessorsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_INITIALIZER_WITH_EXPLICIT_FIELD_DECLARATION) { firDiagnostic ->
        PropertyInitializerWithExplicitFieldDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MIXING_FUNCTIONAL_KINDS_IN_SUPERTYPES) { firDiagnostic ->
        MixingFunctionalKindsInSupertypesImpl(
            firDiagnostic.a.map { functionTypeKind ->
                KaFirFunctionTypeFamily(functionTypeKind)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_NOT_IN_OBJECT_OR_CLASS_COMPANION) { firDiagnostic ->
        JvmStaticNotInObjectOrClassCompanionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions138() {
    add(FirWebCommonErrors.JS_QUALIFIER_PROHIBITED_ON_NON_EXTERNAL.errorFactory) { firDiagnostic ->
        JsQualifierProhibitedOnNonExternalErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NAMED_CONTEXT_PARAMETER_IN_FUNCTION_TYPE) { firDiagnostic ->
        NamedContextParameterInFunctionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_DECLARATION_WITH_BODY) { firDiagnostic ->
        ExpectedDeclarationWithBodyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MIXING_SUSPEND_AND_NON_SUSPEND_SUPERTYPES) { firDiagnostic ->
        MixingSuspendAndNonSuspendSupertypesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.VALUE_CLASS_EXTENDS_VALUE_CLASS_COMPILED_AS_IDENTITY_CLASS) { firDiagnostic ->
        ValueClassExtendsValueClassCompiledAsIdentityClassImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.ILLEGAL_JAVA_LANG_RECORD_SUPERTYPE) { firDiagnostic ->
        IllegalJavaLangRecordSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.OVERRIDING_EXTERNAL_FUN_WITH_OPTIONAL_PARAMS_WITH_FAKE) { firDiagnostic ->
        OverridingExternalFunWithOptionalParamsWithFakeImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.CANNOT_CHECK_FOR_EXTERNAL_INTERFACE) { firDiagnostic ->
        CannotCheckForExternalInterfaceImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INCOMPATIBLE_THROWS_OVERRIDE) { firDiagnostic ->
        IncompatibleThrowsOverrideImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions139() {
    add(FirErrors.SPREAD_OF_NULLABLE) { firDiagnostic ->
        SpreadOfNullableImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CALLABLE_REFERENCE_TO_ANNOTATION_CONSTRUCTOR) { firDiagnostic ->
        CallableReferenceToAnnotationConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_INFER_VALUE_PARAMETER_TYPE) { firDiagnostic ->
        CannotInferValueParameterTypeImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_A_MULTIPLATFORM_COMPILATION) { firDiagnostic ->
        NotAMultiplatformCompilationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_INITIALIZER_OF_EXTERNAL_DECLARATION) { firDiagnostic ->
        WrongInitializerOfExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions140() {
    add(FirErrors.DATA_CLASS_VARARG_PARAMETER) { firDiagnostic ->
        DataClassVarargParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUBCLASS_OPT_IN_INAPPLICABLE) { firDiagnostic ->
        SubclassOptInInapplicableImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VARIANCE_ON_TYPE_PARAMETER_NOT_ALLOWED) { firDiagnostic ->
        VarianceOnTypeParameterNotAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ADAPTED_CALLABLE_REFERENCE_AGAINST_REFLECTION_TYPE) { firDiagnostic ->
        AdaptedCallableReferenceAgainstReflectionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DYNAMIC_NOT_ALLOWED) { firDiagnostic ->
        DynamicNotAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.EXTERNAL_DECLARATION_WITH_CONTEXT_PARAMETERS) { firDiagnostic ->
        ExternalDeclarationWithContextParametersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions141() {
    add(FirErrors.PROPERTY_WITH_NO_TYPE_NO_INITIALIZER) { firDiagnostic ->
        PropertyWithNoTypeNoInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_CALL_ON_NOT_NULL) { firDiagnostic ->
        UselessCallOnNotNullImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LESS_VISIBLE_TYPE_ACCESS_IN_INLINE.errorFactory) { firDiagnostic ->
        LessVisibleTypeAccessInInlineErrorImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.PROPERTY_DELEGATION_BY_DYNAMIC) { firDiagnostic ->
        PropertyDelegationByDynamicImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions142() {
    add(FirErrors.NEXT_NONE_APPLICABLE) { firDiagnostic ->
        NextNoneApplicableImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_TYPE_ARGUMENTS_IN_PROPERTY_ACCESS_WARNING) { firDiagnostic ->
        ExplicitTypeArgumentsInPropertyAccessWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPE_ALIAS_NOT_TO_CLASS) { firDiagnostic ->
        ActualTypeAliasNotToClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATE_SPECIAL_FUNCTION_MISSING) { firDiagnostic ->
        DelegateSpecialFunctionMissingImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_DEFAULT_FUNCTIONAL_PARAMETER_FOR_INLINE) { firDiagnostic ->
        InvalidDefaultFunctionalParameterForInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BUILDER_INFERENCE_MULTI_LAMBDA_RESTRICTION) { firDiagnostic ->
        BuilderInferenceMultiLambdaRestrictionImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions143() {
    add(FirErrors.REDUNDANT_INTERPOLATION_PREFIX) { firDiagnostic ->
        RedundantInterpolationPrefixImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTEXT_PARAMETER_WITHOUT_NAME) { firDiagnostic ->
        ContextParameterWithoutNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_PARAMETER_AS_REIFIED) { firDiagnostic ->
        TypeParameterAsReifiedImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_BACKING_FIELD_IN_INTERFACE) { firDiagnostic ->
        ExplicitBackingFieldInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPE_ALIAS_WITH_COMPLEX_SUBSTITUTION) { firDiagnostic ->
        ActualTypeAliasWithComplexSubstitutionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_DEFAULT_VALUE_FOR_EXTERNAL_FUN_PARAMETER) { firDiagnostic ->
        WrongDefaultValueForExternalFunParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CONSTRUCTOR_OVERRIDES_ALREADY_OVERRIDDEN_OBJC_INITIALIZER) { firDiagnostic ->
        ConstructorOverridesAlreadyOverriddenObjcInitializerImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions144() {
    add(FirErrors.AMBIGUOUSLY_RESOLVED_EQUALITY_BOUND_ARGUMENT) { firDiagnostic ->
        AmbiguouslyResolvedEqualityBoundArgumentImpl(
            firDiagnostic.a.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_MARKER_CAN_ONLY_BE_USED_AS_ANNOTATION_OR_ARGUMENT_IN_OPT_IN) { firDiagnostic ->
        OptInMarkerCanOnlyBeUsedAsAnnotationOrArgumentInOptInImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_OR_FINAL_OR_ABSTRACT) { firDiagnostic ->
        MustBeInitializedOrFinalOrAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNMENT_OPERATOR_SHOULD_RETURN_UNIT) { firDiagnostic ->
        AssignmentOperatorShouldReturnUnitImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_SINGLE_EXPRESSION_STRING_TEMPLATE) { firDiagnostic ->
        RedundantSingleExpressionStringTemplateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RECURSION_IN_INLINE) { firDiagnostic ->
        RecursionInInlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LESS_VISIBLE_TYPE_IN_INLINE_ACCESSED_SIGNATURE.warningFactory) { firDiagnostic ->
        LessVisibleTypeInInlineAccessedSignatureWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaSymbolVisibility(),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JAVA_CLASS_PROPERTY_REFERENCE.errorFactory) { firDiagnostic ->
        JavaClassPropertyReferenceErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions145() {
    add(FirErrors.UNSUPPORTED_FEATURE) { firDiagnostic ->
        UnsupportedFeatureImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_CLASS_AS_FUNCTION) { firDiagnostic ->
        ExpectClassAsFunctionImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_SUPERTYPE_THROUGH_TYPEALIAS.warningFactory) { firDiagnostic ->
        NullableSupertypeThroughTypealiasWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ASSIGNING_SINGLE_ELEMENT_TO_VARARG_IN_NAMED_FORM_FUNCTION.warningFactory) { firDiagnostic ->
        AssigningSingleElementToVarargInNamedFormFunctionWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERENCE_ERROR) { firDiagnostic ->
        InferenceErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPLICIT_NOTHING_PROPERTY_TYPE) { firDiagnostic ->
        ImplicitNothingPropertyTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FINITE_BOUNDS_VIOLATION) { firDiagnostic ->
        FiniteBoundsViolationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_PROPERTY_WITH_EXPLICIT_BACKING_FIELD) { firDiagnostic ->
        ExpectPropertyWithExplicitBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.HAS_NEXT_MISSING) { firDiagnostic ->
        HasNextMissingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_PROPERTY_WITH_BACKING_FIELD_DEPRECATION.errorFactory) { firDiagnostic ->
        InlinePropertyWithBackingFieldDeprecationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions146() {
    add(FirErrors.LOCAL_ANNOTATION_CLASS_ERROR) { firDiagnostic ->
        LocalAnnotationClassErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_PARAM_TARGET) { firDiagnostic ->
        InapplicableParamTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_CONTEXT_LISTS) { firDiagnostic ->
        MultipleContextListsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ITERATOR_ON_NULLABLE) { firDiagnostic ->
        IteratorOnNullableImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NAMED_COMPANION_IN_EXPORTED_INTERFACE) { firDiagnostic ->
        NamedCompanionInExportedInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions147() {
    add(FirErrors.CLASS_CANNOT_BE_EXTENDED_DIRECTLY) { firDiagnostic ->
        ClassCannotBeExtendedDirectlyImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_EXPANSION_DEPRECATION) { firDiagnostic ->
        TypealiasExpansionDeprecationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION.errorFactory) { firDiagnostic ->
        InferredTypeVariableIntoEmptyIntersectionErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { coneKotlinType ->
                firSymbolBuilder.typeBuilder.buildKtType(coneKotlinType)
            },
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions148() {
    add(FirErrors.WRAPPED_LHS_IN_ASSIGNMENT.errorFactory) { firDiagnostic ->
        WrappedLhsInAssignmentErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUPER_CALL_WITH_DEFAULT_PARAMETERS) { firDiagnostic ->
        SuperCallWithDefaultParametersImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SAFE_CALLABLE_REFERENCE_CALL) { firDiagnostic ->
        SafeCallableReferenceCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_ILLEGAL_REQUIRES_OPT_IN) { firDiagnostic ->
        ExpectActualIncompatibleIllegalRequiresOptInImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_PUBLIC_CALL_FROM_PUBLIC_INLINE_DEPRECATION) { firDiagnostic ->
        NonPublicCallFromPublicInlineDeprecationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LESS_VISIBLE_TYPE_IN_INLINE_ACCESSED_SIGNATURE.errorFactory) { firDiagnostic ->
        LessVisibleTypeInInlineAccessedSignatureErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.toKaSymbolVisibility(),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_REIFIED) { firDiagnostic ->
        JvmExposeBoxedCannotExposeReifiedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions149() {
    add(FirErrors.DELEGATION_SUPER_CALL_IN_ENUM_CONSTRUCTOR) { firDiagnostic ->
        DelegationSuperCallInEnumConstructorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.BOUND_ON_TYPE_ALIAS_PARAMETER_NOT_ALLOWED) { firDiagnostic ->
        BoundOnTypeAliasParameterNotAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SETTER_PROJECTED_OUT) { firDiagnostic ->
        SetterProjectedOutImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_NOT_ALLOWED) { firDiagnostic ->
        ReturnNotAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions150() {
    add(FirErrors.INVALID_IF_AS_EXPRESSION) { firDiagnostic ->
        InvalidIfAsExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions151() {
    add(FirErrors.ABSTRACT_SUPER_CALL) { firDiagnostic ->
        AbstractSuperCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATION_ERROR_MIGRATION_PERIOD_WARNING) { firDiagnostic ->
        DeprecationErrorMigrationPeriodWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LATEINIT_INTRINSIC_CALL_ON_LATEINIT_VAL) { firDiagnostic ->
        LateinitIntrinsicCallOnLateinitValImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LOCAL_EXTENSION_PROPERTY) { firDiagnostic ->
        LocalExtensionPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_EXPANSION_CAPTURES_OUTER_TYPE_PARAMETERS) { firDiagnostic ->
        TypealiasExpansionCapturesOuterTypeParametersImpl(
            firDiagnostic.a.map { firTypeParameterSymbol ->
                firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firTypeParameterSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_PACKAGE_NAME_NOT_SUPPORTED_IN_FILES_WITH_CLASSES) { firDiagnostic ->
        JvmPackageNameNotSupportedInFilesWithClassesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.MULTIPLE_JS_EXPORT_DEFAULT_IN_ONE_FILE) { firDiagnostic ->
        MultipleJsExportDefaultInOneFileImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions152() {
    add(FirErrors.OUTER_CLASS_ARGUMENTS_REQUIRED) { firDiagnostic ->
        OuterClassArgumentsRequiredImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUST_BE_INITIALIZED_OR_BE_FINAL) { firDiagnostic ->
        MustBeInitializedOrBeFinalImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ERROR_CLASS_EXTENDS_RICH_ERROR) { firDiagnostic ->
        NonErrorClassExtendsRichErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_TO_UNION_TYPE_AS_QUALIFIER) { firDiagnostic ->
        TypealiasToUnionTypeAsQualifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NESTED_CLASS_IN_EXTERNAL_INTERFACE) { firDiagnostic ->
        NestedClassInExternalInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions153() {
    add(FirErrors.IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE) { firDiagnostic ->
        IdentitySensitiveOperationsWithValueTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_FIELD_DECLARATION_MISSING_INITIALIZER) { firDiagnostic ->
        PropertyFieldDeclarationMissingInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions154() {
    add(FirErrors.OTHER_ERROR_WITH_REASON) { firDiagnostic ->
        OtherErrorWithReasonImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.LABEL_NAME_CLASH) { firDiagnostic ->
        LabelNameClashImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_ON_ANNOTATION_ARGUMENT) { firDiagnostic ->
        AnnotationOnAnnotationArgumentImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.GENERIC_QUALIFIER_ON_CONSTRUCTOR_CALL.errorFactory) { firDiagnostic ->
        GenericQualifierOnConstructorCallErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OVERRIDING_FINAL_MEMBER_BY_DELEGATION) { firDiagnostic ->
        OverridingFinalMemberByDelegationImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_ON_PROPERTY_WITH_CUSTOM_ACCESSORS) { firDiagnostic ->
        VolatileIntrinsicCallOnPropertyWithCustomAccessorsImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions155() {
    add(FirJsErrors.CALL_TO_JS_MODULE_WITHOUT_MODULE_SYSTEM) { firDiagnostic ->
        CallToJsModuleWithoutModuleSystemImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_IMPLEMENTED_BY_INHERITED_VAL.warningFactory) { firDiagnostic ->
        VarImplementedByInheritedValWarningImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_EXPANDS_TO_COMPILER_REQUIRED_ANNOTATION.errorFactory) { firDiagnostic ->
        TypealiasExpandsToCompilerRequiredAnnotationErrorImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_PROPERTY_WITH_BACKING_FIELD) { firDiagnostic ->
        InlinePropertyWithBackingFieldImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_IN_ANNOTATION.errorFactory) { firDiagnostic ->
        JvmStaticInAnnotationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions156() {
    add(FirErrors.DEPRECATED_SINCE_KOTLIN_OUTSIDE_KOTLIN_SUBPACKAGE) { firDiagnostic ->
        DeprecatedSinceKotlinOutsideKotlinSubpackageImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED_IN_TYPEALIAS_EXPANSION_DEPRECATION_WARNING) { firDiagnostic ->
        UpperBoundViolatedInTypealiasExpansionDeprecationWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCOMPATIBLE_TYPES_WARNING) { firDiagnostic ->
        IncompatibleTypesWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS) { firDiagnostic ->
        ExpectActualIncompatibleClassModifiersImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CAN_BE_VAL_LATEINIT) { firDiagnostic ->
        CanBeValLateinitImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_FORBIDDEN_AS_CAST) { firDiagnostic ->
        JsNoRuntimeForbiddenAsCastImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_IMPORT_EXPORT_PARAMETER_DEFAULT_VALUE) { firDiagnostic ->
        WasmImportExportParameterDefaultValueImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions157() {
    add(FirErrors.ERROR_SUPPRESSION) { firDiagnostic ->
        ErrorSuppressionImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_WITH_USE_SITE_TARGET_ON_EXPRESSION.warningFactory) { firDiagnostic ->
        AnnotationWithUseSiteTargetOnExpressionWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INAPPLICABLE_INFIX_MODIFIER) { firDiagnostic ->
        InapplicableInfixModifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_WITH_BACKING_FIELD_INSIDE_VALUE_CLASS) { firDiagnostic ->
        PropertyWithBackingFieldInsideValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DYNAMIC_IN_UNION_TYPE) { firDiagnostic ->
        DynamicInUnionTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERLOADS_ABSTRACT) { firDiagnostic ->
        OverloadsAbstractImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_EXTERNAL_INHERITORS_ONLY) { firDiagnostic ->
        JsExternalInheritorsOnlyImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_THREAD_LOCAL) { firDiagnostic ->
        InapplicableThreadLocalImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions158() {
    add(FirErrors.ANNOTATION_PARAMETER_DEFAULT_VALUE_MUST_BE_CONSTANT) { firDiagnostic ->
        AnnotationParameterDefaultValueMustBeConstantImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_MODIFIER) { firDiagnostic ->
        DeprecatedModifierImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_WITH_BACKING_FIELD_INSIDE_WILL_BECOME_VALUE_CLASS) { firDiagnostic ->
        PropertyWithBackingFieldInsideWillBecomeValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_NO_RUNTIME_INTERFACE_AS_REIFIED_TYPE_ARGUMENT) { firDiagnostic ->
        JsNoRuntimeInterfaceAsReifiedTypeArgumentImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_SHARED_IMMUTABLE_PROPERTY) { firDiagnostic ->
        InapplicableSharedImmutablePropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions159() {
    add(FirJsErrors.JS_NAME_PROHIBITED_FOR_NAMED_NATIVE) { firDiagnostic ->
        JsNameProhibitedForNamedNativeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_MEMBER_NOT_IMPLEMENTED_BY_ENUM_ENTRY) { firDiagnostic ->
        AbstractMemberNotImplementedByEnumEntryImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_ANNOTATIONS_NOT_MATCH_EXPECT) { firDiagnostic ->
        ActualAnnotationsNotMatchExpectImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c?.psi,
            firDiagnostic.d.toKaExpectActualAnnotationsIncompatibilityType(firSymbolBuilder),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNNECESSARY_SAFE_CALL) { firDiagnostic ->
        UnnecessarySafeCallImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CANNOT_CHECK_FOR_FORWARD_DECLARATION) { firDiagnostic ->
        CannotCheckForForwardDeclarationImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions160() {
    add(FirErrors.IMPLICIT_PROPERTY_TYPE_MAKES_BEHAVIOR_ORDER_DEPENDANT_ERROR) { firDiagnostic ->
        ImplicitPropertyTypeMakesBehaviorOrderDependantErrorImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPONENT_FUNCTION_AMBIGUITY) { firDiagnostic ->
        ComponentFunctionAmbiguityImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_WITHOUT_INITIALIZER) { firDiagnostic ->
        ConstValWithoutInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROTECTED_CALL_FROM_PUBLIC_INLINE_ERROR) { firDiagnostic ->
        ProtectedCallFromPublicInlineErrorImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirSyntaxErrors.TRAILING_WHITESPACE_REQUIRED) { firDiagnostic ->
        TrailingWhitespaceRequiredImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INVALID_OBJC_NAME_FIRST_CHAR) { firDiagnostic ->
        InvalidObjcNameFirstCharImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions161() {
    add(FirErrors.BREAK_OR_CONTINUE_OUTSIDE_A_LOOP) { firDiagnostic ->
        BreakOrContinueOutsideALoopImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MUTABLE_PROPERTY_WITH_CAPTURED_TYPE) { firDiagnostic ->
        MutablePropertyWithCapturedTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_INLINE_MEMBER_VAL_INITIALIZATION) { firDiagnostic ->
        NonInlineMemberValInitializationImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_COMPANION_BLOCK_MEMBER) { firDiagnostic ->
        IllegalCompanionBlockMemberImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NON_EXPORTABLE_TYPE_IN_SYNTHETIC_COPY_FUNCTION_WITH_EXPOSED_COPY_VISIBILITY) { firDiagnostic ->
        NonExportableTypeInSyntheticCopyFunctionWithExposedCopyVisibilityImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_ACTUAL_EXTERNAL_INTERFACE_WHILE_EXPECT_WITHOUT_JS_NO_RUNTIME) { firDiagnostic ->
        JsActualExternalInterfaceWhileExpectWithoutJsNoRuntimeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions162() {
    add(FirErrors.PROJECTION_IN_TYPE_OF_ANNOTATION_MEMBER.errorFactory) { firDiagnostic ->
        ProjectionInTypeOfAnnotationMemberErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_VALUE_PARAMETER_NOINLINE) { firDiagnostic ->
        ExpectActualIncompatibleValueParameterNoinlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNINITIALIZED_ENUM_ENTRY) { firDiagnostic ->
        UninitializedEnumEntryImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPLICIT_BOXING_IN_IDENTITY_EQUALS) { firDiagnostic ->
        ImplicitBoxingInIdentityEqualsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.IMPLEMENTING_FUNCTION_INTERFACE) { firDiagnostic ->
        ImplementingFunctionInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions163() {
    add(FirErrors.CONFLICTING_PROJECTION_IN_TYPEALIAS_EXPANSION) { firDiagnostic ->
        ConflictingProjectionInTypealiasExpansionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABBREVIATED_NOTHING_PROPERTY_TYPE) { firDiagnostic ->
        AbbreviatedNothingPropertyTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_VARIANCE_CONFLICT_ERROR) { firDiagnostic ->
        TypeVarianceConflictErrorImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic.c,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.d),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_WHEN_NO_EXPLICIT_OVERRIDE_DEPRECATION.warningFactory) { firDiagnostic ->
        MultipleDefaultsInheritedFromSupertypesWhenNoExplicitOverrideDeprecationWarningImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_TAIL_RECURSIVE_CALL) { firDiagnostic ->
        NonTailRecursiveCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_PROPERTY_INITIALIZER) { firDiagnostic ->
        ExpectedPropertyInitializerImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNCHECKED_CAST) { firDiagnostic ->
        UncheckedCastImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONFLICTING_IMPORT) { firDiagnostic ->
        ConflictingImportImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_ON_EXTERNAL_IN_INTERFACE) { firDiagnostic ->
        JvmStaticOnExternalInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.NON_LITERAL_OBJC_NAME_ARG) { firDiagnostic ->
        NonLiteralObjcNameArgImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions164() {
    add(FirErrors.VARARG_OUTSIDE_PARENTHESES) { firDiagnostic ->
        VarargOutsideParenthesesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_DEPRECATION.errorFactory) { firDiagnostic ->
        MultipleDefaultsInheritedFromSupertypesDeprecationErrorImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PROPERTY_TYPE_MISMATCH_BY_DELEGATION) { firDiagnostic ->
        PropertyTypeMismatchByDelegationImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_PROPERTY_WITH_SETTER) { firDiagnostic ->
        AbstractPropertyWithSetterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPEALIAS_AS_CALLABLE_QUALIFIER_IN_IMPORT.errorFactory) { firDiagnostic ->
        TypealiasAsCallableQualifierInImportErrorImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions165() {
    add(FirErrors.COMPILER_REQUIRED_ANNOTATION_ARGUMENT_MUST_BE_LITERAL.warningFactory) { firDiagnostic ->
        CompilerRequiredAnnotationArgumentMustBeLiteralWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_PARAMETER_TYPE) { firDiagnostic ->
        ExposedParameterTypeImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPOSED_SUPER_CLASS) { firDiagnostic ->
        ExposedSuperClassImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_INFER_VISIBILITY) { firDiagnostic ->
        CannotInferVisibilityImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSAFE_CAST_RELYING_ON_NULL) { firDiagnostic ->
        UnsafeCastRelyingOnNullImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INVALID_REFINES_IN_SWIFT_TARGETS) { firDiagnostic ->
        InvalidRefinesInSwiftTargetsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions166() {
    add(FirJsErrors.CALL_FROM_UMD_MUST_BE_JS_MODULE_AND_JS_NON_MODULE) { firDiagnostic ->
        CallFromUmdMustBeJsModuleAndJsNonModuleImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_TYPE_MISMATCH_ON_OVERRIDE) { firDiagnostic ->
        VarTypeMismatchOnOverrideImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUN_INTERFACE_CANNOT_HAVE_ABSTRACT_PROPERTIES) { firDiagnostic ->
        FunInterfaceCannotHaveAbstractPropertiesImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMMA_IN_WHEN_CONDITION_WITH_WHEN_GUARD) { firDiagnostic ->
        CommaInWhenConditionWithWhenGuardImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DECLARATION_CANT_BE_INLINED_DEPRECATION.errorFactory) { firDiagnostic ->
        DeclarationCantBeInlinedDeprecationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.DELEGATION_BY_IN_JVM_RECORD) { firDiagnostic ->
        DelegationByInJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions167() {
    add(FirErrors.OPT_IN_MARKER_WITH_WRONG_RETENTION) { firDiagnostic ->
        OptInMarkerWithWrongRetentionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CANNOT_IMPLEMENT_INTERFACE_BY_DELEGATION) { firDiagnostic ->
        ValueClassCannotImplementInterfaceByDelegationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_EXTERNAL_DECLARATION) { firDiagnostic ->
        ExpectedExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNREACHABLE_CODE) { firDiagnostic ->
        UnreachableCodeImpl(
            firDiagnostic.a.map { ktSourceElement ->
                ktSourceElement.psi
            },
            firDiagnostic.b.map { ktSourceElement ->
                ktSourceElement.psi
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_FUNCTION_AS_OPERATOR) { firDiagnostic ->
        NotFunctionAsOperatorImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_IN_FUNCTION_WITH_EXPRESSION_BODY_WARNING) { firDiagnostic ->
        ReturnInFunctionWithExpressionBodyWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_SUSPEND_PROPERTY_ACCESS) { firDiagnostic ->
        IllegalSuspendPropertyAccessImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.THROWS_IN_ANNOTATION.errorFactory) { firDiagnostic ->
        ThrowsInAnnotationErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INVALID_OBJC_NAME_CHARS) { firDiagnostic ->
        InvalidObjcNameCharsImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions168() {
    add(FirJsErrors.JS_BUILTIN_NAME_CLASH) { firDiagnostic ->
        JsBuiltinNameClashImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INCONSISTENT_SUSPEND_IN_OF_OVERLOADS) { firDiagnostic ->
        InconsistentSuspendInOfOverloadsImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_WITHOUT_JVM_INLINE_ANNOTATION) { firDiagnostic ->
        ValueClassWithoutJvmInlineAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DYNAMIC_RECEIVER_EXPECTED_BUT_WAS_NON_DYNAMIC) { firDiagnostic ->
        DynamicReceiverExpectedButWasNonDynamicImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INC_DEC_SHOULD_NOT_RETURN_UNIT) { firDiagnostic ->
        IncDecShouldNotReturnUnitImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.FORWARD_DECLARATION_AS_REIFIED_TYPE_ARGUMENT) { firDiagnostic ->
        ForwardDeclarationAsReifiedTypeArgumentImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JS_AND_WASM_EXPORTS_ON_SAME_DECLARATION) { firDiagnostic ->
        JsAndWasmExportsOnSameDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.NESTED_WASM_IMPORT) { firDiagnostic ->
        NestedWasmImportImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions169() {
    add(FirErrors.ANNOTATION_WITH_USE_SITE_TARGET_ON_EXPRESSION.errorFactory) { firDiagnostic ->
        AnnotationWithUseSiteTargetOnExpressionErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NONE_APPLICABLE) { firDiagnostic ->
        NoneApplicableImpl(
            firDiagnostic.a.map { pair ->
                firSymbolBuilder.buildSymbol(pair.first) to pair.second.map { string ->
                                    string
                                }
            },
            firDiagnostic.b?.psi,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MANY_COMPANION_OBJECTS) { firDiagnostic ->
        ManyCompanionObjectsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions170() {
    add(FirErrors.UNRESOLVED_REFERENCE_WRONG_RECEIVER) { firDiagnostic ->
        UnresolvedReferenceWrongReceiverImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED.errorFactory) { firDiagnostic ->
        DataClassCopyVisibilityWillBeChangedErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER) { firDiagnostic ->
        WillBecomeValueClassConstructorNotFinalReadOnlyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER) { firDiagnostic ->
        NameInConstraintIsNotATypeParameterImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING) { firDiagnostic ->
        ExpectActualClassifiersAreInBetaWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CAST_NEVER_SUCCEEDS) { firDiagnostic ->
        CastNeverSucceedsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DECLARATION_CANT_BE_INLINED_DEPRECATION.warningFactory) { firDiagnostic ->
        DeclarationCantBeInlinedDeprecationWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.EXTERNAL_DECLARATION_CANNOT_BE_INLINED) { firDiagnostic ->
        ExternalDeclarationCannotBeInlinedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions171() {
    add(FirErrors.MISSING_DEPENDENCY_CLASS_IN_PARAMETER_WITH_DEFAULT_VALUE) { firDiagnostic ->
        MissingDependencyClassInParameterWithDefaultValueImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NULLABLE_SUPERTYPE_THROUGH_TYPEALIAS.errorFactory) { firDiagnostic ->
        NullableSupertypeThroughTypealiasErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_TYPE_ARGUMENTS_ON_RHS) { firDiagnostic ->
        NoTypeArgumentsOnRhsImpl(
            firDiagnostic.a,
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SETTER_VISIBILITY_INCONSISTENT_WITH_PROPERTY_VISIBILITY) { firDiagnostic ->
        SetterVisibilityInconsistentWithPropertyVisibilityImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_LABEL_WARNING) { firDiagnostic ->
        RedundantLabelWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR) { firDiagnostic ->
        MultipleTypeParametersCanHoldErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_DELEGATION) { firDiagnostic ->
        ExternalDelegationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CONFLICTING_OBJC_OVERLOADS) { firDiagnostic ->
        ConflictingObjcOverloadsImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions172() {
    add(FirErrors.DIVISION_BY_ZERO) { firDiagnostic ->
        DivisionByZeroImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_SOURCE_ANNOTATION_ON_INLINED_LAMBDA_EXPRESSION) { firDiagnostic ->
        NonSourceAnnotationOnInlinedLambdaExpressionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IDENTITY_BASED_MEMBER_IN_WILL_BECOME_VALUE_CLASS) { firDiagnostic ->
        IdentityBasedMemberInWillBecomeValueClassImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOTHING_TO_OVERRIDE) { firDiagnostic ->
        NothingToOverrideImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRIVATE_FUNCTION_WITH_NO_BODY) { firDiagnostic ->
        PrivateFunctionWithNoBodyImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.USELESS_ELVIS_RIGHT_IS_NULL) { firDiagnostic ->
        UselessElvisRightIsNullImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SAFE_CAST_RELYING_ON_NULL) { firDiagnostic ->
        SafeCastRelyingOnNullImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_NOT_APPLICABLE_WARNING) { firDiagnostic ->
        EqualityNotApplicableWarningImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions173() {
    add(FirErrors.ANNOTATION_ARGUMENT_MUST_BE_CONST) { firDiagnostic ->
        AnnotationArgumentMustBeConstImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_OPEN_IN_INTERFACE) { firDiagnostic ->
        RedundantOpenInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_CONTEXT_ARGUMENT) { firDiagnostic ->
        NoContextArgumentImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MISPLACED_TYPE_PARAMETER_CONSTRAINTS) { firDiagnostic ->
        MisplacedTypeParameterConstraintsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IMPOSSIBLE_IS_CHECK_DEPRECATION.errorFactory) { firDiagnostic ->
        ImpossibleIsCheckDeprecationErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.ACCIDENTAL_OVERRIDE_CLASH_BY_JVM_SIGNATURE) { firDiagnostic ->
        AccidentalOverrideClashByJvmSignatureImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.RECEIVER_MUTABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS) { firDiagnostic ->
        ReceiverMutabilityMismatchBasedOnJavaAnnotationsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions174() {
    add(FirErrors.MISSING_DEPENDENCY_SUPERCLASS_WARNING) { firDiagnostic ->
        MissingDependencySuperclassWarningImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_CONSISTENT_COPY_AND_EXPOSED_COPY_ARE_INCOMPATIBLE_ANNOTATIONS) { firDiagnostic ->
        DataClassConsistentCopyAndExposedCopyAreIncompatibleAnnotationsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED.warningFactory) { firDiagnostic ->
        DataClassCopyVisibilityWillBeChangedWarningImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED_DEPRECATION_WARNING) { firDiagnostic ->
        UpperBoundViolatedDeprecationWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PACKAGE_CONFLICTS_WITH_CLASSIFIER) { firDiagnostic ->
        PackageConflictsWithClassifierImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SINGLE_ANONYMOUS_FUNCTION_WITH_NAME.errorFactory) { firDiagnostic ->
        SingleAnonymousFunctionWithNameErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INTEGER_LITERAL_CAST_INSTEAD_OF_TO_CALL) { firDiagnostic ->
        IntegerLiteralCastInsteadOfToCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNUSED_ANONYMOUS_PARAMETER) { firDiagnostic ->
        UnusedAnonymousParameterImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_ACCESS_TO_ENTRIES_AS_QUALIFIER) { firDiagnostic ->
        DeprecatedAccessToEntriesAsQualifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_DEFAULT_WITHOUT_COMPATIBILITY_NOT_IN_ENABLE_MODE) { firDiagnostic ->
        JvmDefaultWithoutCompatibilityNotInEnableModeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions175() {
    add(FirErrors.SUPERTYPE_APPEARS_TWICE) { firDiagnostic ->
        SupertypeAppearsTwiceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER) { firDiagnostic ->
        ValueClassConstructorNotFinalReadOnlyParameterImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CANNOT_WEAKEN_ACCESS_PRIVILEGE) { firDiagnostic ->
        CannotWeakenAccessPrivilegeImpl(
            firDiagnostic.a.asKaSymbolVisibility,
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPE_ALIAS_TO_CLASS_WITH_DECLARATION_SITE_VARIANCE) { firDiagnostic ->
        ActualTypeAliasToClassWithDeclarationSiteVarianceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEFAULT_ARGUMENTS_IN_EXPECT_WITH_ACTUAL_TYPEALIAS) { firDiagnostic ->
        DefaultArgumentsInExpectWithActualTypealiasImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONTRACT_NOT_ALLOWED) { firDiagnostic ->
        ContractNotAllowedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions176() {
    add(FirErrors.WRONG_MODIFIER_CONTAINING_DECLARATION) { firDiagnostic ->
        WrongModifierContainingDeclarationImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DEPRECATED_SMARTCAST_ON_DELEGATED_PROPERTY) { firDiagnostic ->
        DeprecatedSmartcastOnDelegatedPropertyImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_PROPERTY_WITH_GETTER) { firDiagnostic ->
        AbstractPropertyWithGetterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_CLASS_TYPE_PARAMETER_UPPER_BOUNDS) { firDiagnostic ->
        ExpectActualIncompatibleClassTypeParameterUpperBoundsImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_OPT_IN_ANNOTATION) { firDiagnostic ->
        ExpectActualOptInAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.CONFLICT_VERSION_AND_JVM_OVERLOADS_ANNOTATION) { firDiagnostic ->
        ConflictVersionAndJvmOverloadsAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions177() {
    add(FirErrors.EXPOSED_TYPEALIAS_EXPANDED_TYPE) { firDiagnostic ->
        ExposedTypealiasExpandedTypeImpl(
            firDiagnostic.a.toKaSymbolVisibility(),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic.c.toKaRelationToType(),
            firDiagnostic.d.toKaSymbolVisibility(),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REPEATED_MODIFIER) { firDiagnostic ->
        RepeatedModifierImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RETURN_VALUE_NOT_USED) { firDiagnostic ->
        ReturnValueNotUsedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.SUBTYPE_OF_HIDDEN_FROM_OBJC) { firDiagnostic ->
        SubtypeOfHiddenFromObjcImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions178() {
    add(FirErrors.EQUALITY_NOT_APPLICABLE_BY_EQUALITY_BOUNDS) { firDiagnostic ->
        EqualityNotApplicableByEqualityBoundsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic.d,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_INFERENCE_ONLY_INPUT_TYPES_ERROR) { firDiagnostic ->
        TypeInferenceOnlyInputTypesErrorImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NEXT_AMBIGUITY) { firDiagnostic ->
        NextAmbiguityImpl(
            firDiagnostic.a.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.UNSUPPORTED_REFLECTION_API) { firDiagnostic ->
        UnsupportedReflectionApiImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.SUSPEND_OVERRIDDEN_BY_NON_SUSPEND) { firDiagnostic ->
        SuspendOverriddenByNonSuspendImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_SUSPEND_OVERRIDDEN_BY_SUSPEND) { firDiagnostic ->
        NonSuspendOverriddenBySuspendImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANONYMOUS_FUNCTION_WITH_NAME) { firDiagnostic ->
        AnonymousFunctionWithNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.UPPER_BOUND_VIOLATED_BASED_ON_JAVA_ANNOTATIONS) { firDiagnostic ->
        UpperBoundViolatedBasedOnJavaAnnotationsImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.MUST_BE_UNIT_TYPE) { firDiagnostic ->
        MustBeUnitTypeImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions179() {
    add(FirErrors.DEFINITELY_NON_NULLABLE_AS_REIFIED) { firDiagnostic ->
        DefinitelyNonNullableAsReifiedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CAPTURED_VAL_INITIALIZATION) { firDiagnostic ->
        CapturedValInitializationImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_CONDITION) { firDiagnostic ->
        ExpectedConditionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_UNION_RECEIVER) { firDiagnostic ->
        CompanionExtensionUnionReceiverImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions180() {
    add(FirErrors.NESTED_CLASS_NOT_ALLOWED_IN_LOCAL.warningFactory) { firDiagnostic ->
        NestedClassNotAllowedInLocalWarningImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_PROJECTION) { firDiagnostic ->
        RedundantProjectionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DELEGATE_USES_EXTENSION_PROPERTY_TYPE_PARAMETER_ERROR) { firDiagnostic ->
        DelegateUsesExtensionPropertyTypeParameterErrorImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNNAMED_DELEGATED_PROPERTY) { firDiagnostic ->
        UnnamedDelegatedPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NON_DATA_VALUE_CLASS_JVM_RECORD) { firDiagnostic ->
        NonDataValueClassJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions181() {
    add(FirJsErrors.DATA_CLASS_COPY_JS_EXPORTABILITY_WILL_BE_CHANGED.errorFactory) { firDiagnostic ->
        DataClassCopyJsExportabilityWillBeChangedErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.UNCHECKED_CAST_TO_FORWARD_DECLARATION) { firDiagnostic ->
        UncheckedCastToForwardDeclarationImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions182() {
    add(FirErrors.INVISIBLE_REFERENCE_WARNING) { firDiagnostic ->
        InvisibleReferenceWarningImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.asKaSymbolVisibility,
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ANNOTATION_ARGUMENT_MUST_BE_KCLASS_LITERAL) { firDiagnostic ->
        AnnotationArgumentMustBeKclassLiteralImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_CLASS_NOT_TOP_LEVEL) { firDiagnostic ->
        WillBecomeValueClassNotTopLevelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_CLASS_OPEN) { firDiagnostic ->
        WillBecomeValueClassOpenImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TAILREC_ON_VIRTUAL_MEMBER_ERROR) { firDiagnostic ->
        TailrecOnVirtualMemberErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_ILLEGAL_RECEIVER) { firDiagnostic ->
        CompanionExtensionIllegalReceiverImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.COMPANION_OBJECT_IN_EXTERNAL_INTERFACE) { firDiagnostic ->
        CompanionObjectInExternalInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INVALID_OBJC_NAME) { firDiagnostic ->
        InvalidObjcNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions183() {
    add(FirJsErrors.JS_NAME_CLASH) { firDiagnostic ->
        JsNameClashImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { firBasedSymbol ->
                firSymbolBuilder.buildSymbol(firBasedSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPTIONAL_DECLARATION_OUTSIDE_OF_ANNOTATION_ENTRY) { firDiagnostic ->
        OptionalDeclarationOutsideOfAnnotationEntryImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NOT_YET_SUPPORTED_IN_INLINE) { firDiagnostic ->
        NotYetSupportedInInlineImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_CANNOT_EXPOSE_PRIVATE) { firDiagnostic ->
        JvmExposeBoxedCannotExposePrivateImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.NOT_EXPORTED_OR_EXTERNAL_ACTUAL_DECLARATION_WHILE_EXPECT_IS_EXPORTED) { firDiagnostic ->
        NotExportedOrExternalActualDeclarationWhileExpectIsExportedImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions184() {
    add(FirErrors.UNRESOLVED_EQUALITY_BOUND_ARGUMENT) { firDiagnostic ->
        UnresolvedEqualityBoundArgumentImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WILL_BECOME_VALUE_CLASS_CANNOT_IMPLEMENT_INTERFACE_BY_DELEGATION) { firDiagnostic ->
        WillBecomeValueClassCannotImplementInterfaceByDelegationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ITERATOR_MISSING) { firDiagnostic ->
        IteratorMissingImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.WRONG_TYPE_FOR_JAVA_OVERRIDE) { firDiagnostic ->
        WrongTypeForJavaOverrideImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions185() {
    add(FirErrors.NOT_AN_ANNOTATION_CLASS) { firDiagnostic ->
        NotAnAnnotationClassImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NATIVE_SETTER_WRONG_RETURN_TYPE) { firDiagnostic ->
        NativeSetterWrongReturnTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DIFFERENT_NAMES_FOR_THE_SAME_PARAMETER_IN_SUPERTYPES) { firDiagnostic ->
        DifferentNamesForTheSameParameterInSupertypesImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic.d.map { firNamedFunctionSymbol ->
                firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firNamedFunctionSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.WHEN_GUARD_WITHOUT_SUBJECT) { firDiagnostic ->
        WhenGuardWithoutSubjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_STATIC_NOT_IN_OBJECT_OR_COMPANION) { firDiagnostic ->
        JvmStaticNotInObjectOrCompanionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions186() {
    add(FirErrors.FINAL_UPPER_BOUND) { firDiagnostic ->
        FinalUpperBoundImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_FINAL_MEMBER_IN_FINAL_CLASS) { firDiagnostic ->
        NonFinalMemberInFinalClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNNECESSARY_NOT_NULL_ASSERTION) { firDiagnostic ->
        UnnecessaryNotNullAssertionImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNDERSCORE_USAGE_WITHOUT_BACKTICKS) { firDiagnostic ->
        UnderscoreUsageWithoutBackticksImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RESOLVED_TO_UNDERSCORE_NAMED_CATCH_PARAMETER) { firDiagnostic ->
        ResolvedToUnderscoreNamedCatchParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INVALID_VERSIONING_ON_VALUE_CLASS_PARAMETER) { firDiagnostic ->
        InvalidVersioningOnValueClassParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WRONG_JS_FUN_TARGET) { firDiagnostic ->
        WrongJsFunTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions187() {
    add(FirErrors.RESULT_TYPE_MISMATCH) { firDiagnostic ->
        ResultTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.EXTERNAL_DECLARATION_IN_INTERFACE) { firDiagnostic ->
        ExternalDeclarationInInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.MISSING_BUILT_IN_DECLARATION) { firDiagnostic ->
        MissingBuiltInDeclarationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_OBJC_NAME) { firDiagnostic ->
        InapplicableObjcNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions188() {
    add(FirErrors.INTERFACE_WITH_SUPERCLASS) { firDiagnostic ->
        InterfaceWithSuperclassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.OPT_IN_OVERRIDE) { firDiagnostic ->
        OptInOverrideImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_MODIFIER) { firDiagnostic ->
        RedundantModifierImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VALUE_CLASS_HAS_INAPPLICABLE_PARAMETER_TYPE) { firDiagnostic ->
        ValueClassHasInapplicableParameterTypeImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_WILL_BECOME_VALUE_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER) { firDiagnostic ->
        AbstractWillBecomeValueClassConstructorPropertyParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED) { firDiagnostic ->
        TypeArgumentsForOuterClassWhenNestedReferencedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUN_INTERFACE_WITH_SUSPEND_FUNCTION) { firDiagnostic ->
        FunInterfaceWithSuspendFunctionImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNSAFE_CALL) { firDiagnostic ->
        UnsafeCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b?.source?.psi as? KtExpression,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PRE_RELEASE_CLASS) { firDiagnostic ->
        PreReleaseClassImpl(
            firDiagnostic.a,
            firDiagnostic.b.map { string ->
                string
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NULLABILITY_MISMATCH_BASED_ON_EXPLICIT_TYPE_ARGUMENTS_FOR_JAVA) { firDiagnostic ->
        NullabilityMismatchBasedOnExplicitTypeArgumentsForJavaImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERLOADS_WITHOUT_DEFAULT_ARGUMENTS) { firDiagnostic ->
        OverloadsWithoutDefaultArgumentsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INAPPLICABLE_THREAD_LOCAL_TOP_LEVEL) { firDiagnostic ->
        InapplicableThreadLocalTopLevelImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions189() {
    add(FirErrors.ANNOTATION_CLASS_MEMBER) { firDiagnostic ->
        AnnotationClassMemberImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.COMPANION_EXTENSION_RECEIVER_IS_OBJECT) { firDiagnostic ->
        CompanionExtensionReceiverIsObjectImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ERROR_CLASS_HAS_TYPE_PARAMETER) { firDiagnostic ->
        ErrorClassHasTypeParameterImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.ANNOTATION_TARGETS_NON_EXISTENT_ACCESSOR) { firDiagnostic ->
        AnnotationTargetsNonExistentAccessorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.JS_NAME_ON_NON_EXTERNAL_DECLARATION) { firDiagnostic ->
        JsNameOnNonExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions190() {
    add(FirErrors.EXPECT_WILL_BECOME_VALUE_CLASS_WITH_NO_PRIMARY_CONSTRUCTOR_HAS_SECONDARY) { firDiagnostic ->
        ExpectWillBecomeValueClassWithNoPrimaryConstructorHasSecondaryImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MIXING_NAMED_AND_POSITIONAL_ARGUMENTS) { firDiagnostic ->
        MixingNamedAndPositionalArgumentsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NO_ACTUAL_CLASS_MEMBER_FOR_EXPECTED_CLASS) { firDiagnostic ->
        NoActualClassMemberForExpectedClassImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.map { pair ->
                firSymbolBuilder.buildSymbol(pair.first) to pair.second.mapKeys { [mismatch, _] ->
                                    mismatch.toKaExpectActualMatchingCompatibility()
                                }.mapValues { [_, collection] -> 
                                    collection.map { firBasedSymbol ->
                                                            firSymbolBuilder.buildSymbol(firBasedSymbol)
                                                        }
                                }
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DSL_SCOPE_VIOLATION) { firDiagnostic ->
        DslScopeViolationImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.IR_WITH_UNSTABLE_ABI_COMPILED_CLASS) { firDiagnostic ->
        IrWithUnstableAbiCompiledClassImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.INCOMPATIBLE_ANNOTATION_TARGETS) { firDiagnostic ->
        IncompatibleAnnotationTargetsImpl(
            firDiagnostic.a.map { string ->
                string
            },
            firDiagnostic.b.map { string ->
                string
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions191() {
    add(FirErrors.COMPILER_REQUIRED_ANNOTATION_ARGUMENT_MUST_BE_LITERAL.errorFactory) { firDiagnostic ->
        CompilerRequiredAnnotationArgumentMustBeLiteralErrorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DATA_CLASS_OVERRIDE_DEFAULT_VALUES) { firDiagnostic ->
        DataClassOverrideDefaultValuesImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VAR_OVERRIDDEN_BY_VAL) { firDiagnostic ->
        VarOverriddenByValImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPLICIT_BACKING_FIELD_IN_ABSTRACT_PROPERTY) { firDiagnostic ->
        ExplicitBackingFieldInAbstractPropertyImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ILLEGAL_DECLARATION_IN_WHEN_SUBJECT) { firDiagnostic ->
        IllegalDeclarationInWhenSubjectImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.RECEIVER_SHADOWED_BY_CONTEXT_PARAMETER) { firDiagnostic ->
        ReceiverShadowedByContextParameterImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic.c.map { firValueParameterSymbol ->
                firSymbolBuilder.buildSymbol(firValueParameterSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_ON_SUSPEND_ERROR) { firDiagnostic ->
        SynchronizedOnSuspendErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NON_SOURCE_REPEATED_ANNOTATION) { firDiagnostic ->
        NonSourceRepeatedAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.SYNCHRONIZED_BLOCK_ON_VALUE_CLASS_OR_PRIMITIVE.warningFactory) { firDiagnostic ->
        SynchronizedBlockOnValueClassOrPrimitiveWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions192() {
    add(FirErrors.DATA_CLASS_CONSISTENT_COPY_WRONG_ANNOTATION_TARGET) { firDiagnostic ->
        DataClassConsistentCopyWrongAnnotationTargetImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.THROWABLE_TYPE_MISMATCH) { firDiagnostic ->
        ThrowableTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.KCLASS_WITH_NULLABLE_TYPE_PARAMETER_IN_SIGNATURE) { firDiagnostic ->
        KclassWithNullableTypeParameterInSignatureImpl(
            firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ONLY_ONE_CLASS_BOUND_ALLOWED) { firDiagnostic ->
        OnlyOneClassBoundAllowedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ATOMIC_REF_WITHOUT_CONSISTENT_IDENTITY) { firDiagnostic ->
        AtomicRefWithoutConsistentIdentityImpl(
            firDiagnostic.a,
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_DEPRECATION.warningFactory) { firDiagnostic ->
        MultipleDefaultsInheritedFromSupertypesDeprecationWarningImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_FUNCTION_IN_NON_ABSTRACT_CLASS) { firDiagnostic ->
        AbstractFunctionInNonAbstractClassImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ABSTRACT_FUNCTION_WITH_NO_BODY) { firDiagnostic ->
        NonAbstractFunctionWithNoBodyImpl(
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_CLASS_CONSTRUCTOR_DELEGATION_CALL) { firDiagnostic ->
        ExpectedClassConstructorDelegationCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_SUSPEND_FUNCTION_TYPE_UNSUPPORTED) { firDiagnostic ->
        InlineSuspendFunctionTypeUnsupportedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWasmErrors.WASM_EXPORT_ON_EXTERNAL_DECLARATION) { firDiagnostic ->
        WasmExportOnExternalDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions193() {
    add(FirErrors.OPERATOR_CALL_ON_CONSTRUCTOR) { firDiagnostic ->
        OperatorCallOnConstructorImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECTED_PARAMETER_TYPE_MISMATCH) { firDiagnostic ->
        ExpectedParameterTypeMismatchImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_ON_UNSUPPORTED_TYPE) { firDiagnostic ->
        VolatileIntrinsicCallOnUnsupportedTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_ON_STATIC_PROPERTY) { firDiagnostic ->
        VolatileIntrinsicCallOnStaticPropertyImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EXPECT_ACTUAL_INCOMPATIBLE_VALUE_PARAMETER_CROSSINLINE) { firDiagnostic ->
        ExpectActualIncompatibleValueParameterCrossinlineImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_SETTER_PARAMETER_TYPE) { firDiagnostic ->
        RedundantSetterParameterTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.NON_FINAL_JVM_RECORD) { firDiagnostic ->
        NonFinalJvmRecordImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.WRONG_OPERATION_WITH_DYNAMIC) { firDiagnostic ->
        WrongOperationWithDynamicImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.EXTERNAL_INTERFACE_AS_REIFIED_TYPE_ARGUMENT) { firDiagnostic ->
        ExternalInterfaceAsReifiedTypeArgumentImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions194() {
    add(FirErrors.MISSING_DEPENDENCY_CLASS_IN_LAMBDA_PARAMETER) { firDiagnostic ->
        MissingDependencyClassInLambdaParameterImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_PRIVATE_OR_PROTECTED_CONSTRUCTOR_IN_SEALED) { firDiagnostic ->
        NonPrivateOrProtectedConstructorInSealedImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.NATIVE_INDEXER_KEY_SHOULD_BE_STRING_OR_NUMBER) { firDiagnostic ->
        NativeIndexerKeyShouldBeStringOrNumberImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.CONST_VAL_NOT_TOP_LEVEL_OR_OBJECT) { firDiagnostic ->
        ConstValNotTopLevelOrObjectImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.DESTRUCTURING_SHORT_FORM_NAME_MISMATCH) { firDiagnostic ->
        DestructuringShortFormNameMismatchImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPE_ALIAS_TO_NULLABLE_TYPE) { firDiagnostic ->
        ActualTypeAliasToNullableTypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NUMERIC_CAST_NEVER_SUCCEEDS_BUT_CAN_BE_REPLACED_WITH_TO_CALL) { firDiagnostic ->
        NumericCastNeverSucceedsButCanBeReplacedWithToCallImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.OVERLOADS_ANNOTATION_CLASS_CONSTRUCTOR_ERROR) { firDiagnostic ->
        OverloadsAnnotationClassConstructorErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirWebCommonErrors.WRONG_EXTERNAL_DECLARATION) { firDiagnostic ->
        WrongExternalDeclarationImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions195() {
    add(FirErrors.INAPPLICABLE_ALL_TARGET_IN_MULTI_ANNOTATION) { firDiagnostic ->
        InapplicableAllTargetInMultiAnnotationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJsErrors.JS_SYMBOL_ON_TOP_LEVEL_DECLARATION) { firDiagnostic ->
        JsSymbolOnTopLevelDeclarationImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.EQUALITY_BOUND_NOT_SUPERTYPE_OF_CONTAINING_CLASS) { firDiagnostic ->
        EqualityBoundNotSupertypeOfContainingClassImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.INLINE_VALUE_CLASS_WITHOUT_EXPLICIT_INLINE.errorFactory) { firDiagnostic ->
        InlineValueClassWithoutExplicitInlineErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.MULTIPLE_DEFAULTS_INHERITED_FROM_SUPERTYPES_WHEN_NO_EXPLICIT_OVERRIDE) { firDiagnostic ->
        MultipleDefaultsInheritedFromSupertypesWhenNoExplicitOverrideImpl(
            firDiagnostic.a,
            firSymbolBuilder.buildSymbol(firDiagnostic.b),
            firDiagnostic.c.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FORBIDDEN_VARARG_PARAMETER_TYPE) { firDiagnostic ->
        ForbiddenVarargParameterTypeImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_LOCAL_SUSPENSION_POINT) { firDiagnostic ->
        NonLocalSuspensionPointImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions196() {
    add(FirErrors.NULLABLE_SUPERTYPE) { firDiagnostic ->
        NullableSupertypeImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.PLATFORM_CLASS_MAPPED_TO_KOTLIN) { firDiagnostic ->
        PlatformClassMappedToKotlinImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.FUN_INTERFACE_WRONG_COUNT_OF_ABSTRACT_MEMBERS) { firDiagnostic ->
        FunInterfaceWrongCountOfAbstractMembersImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UNEXPECTED_SAFE_CALL) { firDiagnostic ->
        UnexpectedSafeCallImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.NON_ASCENDING_VERSION_ANNOTATION) { firDiagnostic ->
        NonAscendingVersionAnnotationImpl(
            firDiagnostic.a,
            firDiagnostic.b,
            firSymbolBuilder.callableBuilder.buildCallableSymbol(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.JVM_EXPOSE_BOXED_NAME_IS_NOT_JAVA_IDENTIFIER) { firDiagnostic ->
        JvmExposeBoxedNameIsNotJavaIdentifierImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.PROPERTY_HIDES_JAVA_FIELD) { firDiagnostic ->
        PropertyHidesJavaFieldImpl(
            firSymbolBuilder.variableBuilder.buildVariableSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.INCOMPATIBLE_OBJC_REFINEMENT_OVERRIDE) { firDiagnostic ->
        IncompatibleObjcRefinementOverrideImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firRegularClassSymbol ->
                firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firRegularClassSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions197() {
    add(FirErrors.DELEGATION_NOT_TO_INTERFACE) { firDiagnostic ->
        DelegationNotToInterfaceImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSENCE_OF_PRIMARY_CONSTRUCTOR_FOR_WILL_BECOME_VALUE_CLASS) { firDiagnostic ->
        AbsenceOfPrimaryConstructorForWillBecomeValueClassImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.VOLATILE_INTRINSIC_CALL_ON_NON_VOLATILE) { firDiagnostic ->
        VolatileIntrinsicCallOnNonVolatileImpl(
            firSymbolBuilder.buildSymbol(firDiagnostic.a),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ACTUAL_TYPEALIAS_TO_SPECIAL_ANNOTATION) { firDiagnostic ->
        ActualTypealiasToSpecialAnnotationImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.REDUNDANT_MODALITY_MODIFIER) { firDiagnostic ->
        RedundantModalityModifierImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions198() {
    add(FirErrors.ANNOTATION_IN_CONTRACT_ERROR) { firDiagnostic ->
        AnnotationInContractErrorImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.UPPER_BOUND_VIOLATED_IN_LHS_OF_CLASS_LITERAL_WARNING) { firDiagnostic ->
        UpperBoundViolatedInLhsOfClassLiteralWarningImpl(
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.a),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.b),
            firSymbolBuilder.typeBuilder.buildKtType(firDiagnostic.c),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.ILLEGAL_JVM_NAME) { firDiagnostic ->
        IllegalJvmNameImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}

private fun KaDiagnosticConverterBuilder.addConversions199() {
    add(FirJsErrors.NAME_CONTAINS_ILLEGAL_CHARS) { firDiagnostic ->
        NameContainsIllegalCharsImpl(
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirErrors.ABSTRACT_MEMBER_INCORRECTLY_DELEGATED.errorFactory) { firDiagnostic ->
        AbstractMemberIncorrectlyDelegatedErrorImpl(
            firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(firDiagnostic.a),
            firDiagnostic.b.map { firCallableSymbol ->
                firSymbolBuilder.callableBuilder.buildCallableSymbol(firCallableSymbol)
            },
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirJvmErrors.IMPLEMENTATION_BY_DELEGATION_WITH_DIFFERENT_GENERIC_SIGNATURE.warningFactory) { firDiagnostic ->
        ImplementationByDelegationWithDifferentGenericSignatureWarningImpl(
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.a),
            firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(firDiagnostic.b),
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
    add(FirNativeErrors.CONSTRUCTOR_MATCHES_SEVERAL_SUPER_CONSTRUCTORS) { firDiagnostic ->
        ConstructorMatchesSeveralSuperConstructorsImpl(
            firDiagnostic.a,
            firDiagnostic as KtDiagnosticWithSource,
            token,
        )
    }
}
