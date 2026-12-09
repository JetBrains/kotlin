/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.checkers.generator.diagnostics

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageFeature.ProhibitJsQualifierOnMembersAndNonExternals
import org.jetbrains.kotlin.fir.checkers.generator.diagnostics.model.DiagnosticList
import org.jetbrains.kotlin.fir.checkers.generator.diagnostics.model.PositioningStrategyKind
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.util.PrivateForInline

@Suppress("ClassName", "unused")
@OptIn(PrivateForInline::class)
object WEB_COMMON_DIAGNOSTICS_LIST : DiagnosticList("FirWebCommonErrors") {
    val ANNOTATIONS by object : DiagnosticGroup("Annotations") {
        val WRONG_JS_QUALIFIER by error<KtElement>()
        val JS_MODULE_PROHIBITED_ON_VAR by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<ConeKotlinType>("annotation")
        }
        val JS_MODULE_PROHIBITED_ON_NON_EXTERNAL by error<KtElement> {
            parameter<ConeKotlinType>("annotation")
        }
        val NESTED_JS_MODULE_PROHIBITED by error<KtElement> {
            parameter<ConeKotlinType>("annotation")
        }
        val JS_MODULE_PROHIBITED_ON_MEMBER by error<KtElement> {
            parameter<ConeKotlinType>("annotation")
        }
        val JS_MODULE_PROHIBITED_ON_EXTERNAL_INTERFACE by error<KtElement> {
            parameter<ConeKotlinType>("annotation")
        }
        val JS_MODULE_PROHIBITED_IN_FILE_WITH_JS_QUALIFIER by error<KtElement>()
        val JS_QUALIFIER_PROHIBITED_ON_NON_EXTERNAL by deprecationError<KtElement>(ProhibitJsQualifierOnMembersAndNonExternals)
        val JS_QUALIFIER_PROHIBITED_ON_NON_TOP_LEVEL by deprecationError<KtElement>(ProhibitJsQualifierOnMembersAndNonExternals)
        val NATIVE_ANNOTATIONS_ALLOWED_ONLY_ON_MEMBER_FUN by error<KtElement> {
            parameter<ConeKotlinType>("type")
        }
        val JS_NAME_PROHIBITED_FOR_OVERRIDE by error<KtElement>()

        val JS_MODULE_PROHIBITED_ON_VAR_IN_MODULE_FILE by deprecationError<KtElement>(
            LanguageFeature.ProhibitVarInJsModuleFile,
            PositioningStrategyKind.VAL_OR_VAR_NODE,
        ) {
            parameter<String>("message")
        }
    }

    val EXTERNALS by object : DiagnosticGroup("Externals") {
        val NESTED_EXTERNAL_DECLARATION by error<KtExpression>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val WRONG_EXTERNAL_DECLARATION by error<KtExpression>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<String>("classKind")
        }
        val NESTED_CLASS_IN_EXTERNAL_INTERFACE by error<KtExpression>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val COMPANION_OBJECT_IN_EXTERNAL_INTERFACE by error<KtExpression>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val INLINE_EXTERNAL_DECLARATION by error<KtDeclaration>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val NON_ABSTRACT_MEMBER_OF_EXTERNAL_INTERFACE by error<KtExpression>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val EXTERNAL_CLASS_CONSTRUCTOR_PROPERTY_PARAMETER by error<KtParameter>()
        val EXTERNAL_ANONYMOUS_INITIALIZER by error<KtAnonymousInitializer>()
        val EXTERNAL_DELEGATION by error<KtElement>()
        val EXTERNAL_DELEGATED_CONSTRUCTOR_CALL by error<KtElement>()
        val WRONG_BODY_OF_EXTERNAL_DECLARATION by error<KtElement>()
        val WRONG_INITIALIZER_OF_EXTERNAL_DECLARATION by error<KtElement>()
        val WRONG_DEFAULT_VALUE_FOR_EXTERNAL_FUN_PARAMETER by error<KtElement>()
        val CANNOT_CHECK_FOR_EXTERNAL_INTERFACE by error<KtElement> {
            parameter<ConeKotlinType>("targetType")
        }
        val UNCHECKED_CAST_TO_EXTERNAL_INTERFACE by warning<KtElement> {
            parameter<ConeKotlinType>("sourceType")
            parameter<ConeKotlinType>("targetType")
        }
        val EXTERNAL_INTERFACE_AS_CLASS_LITERAL by error<KtElement>()
        val EXTERNAL_INTERFACE_AS_REIFIED_TYPE_ARGUMENT by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<ConeKotlinType>("typeArgument")
        }
        val NAMED_COMPANION_IN_EXTERNAL_INTERFACE by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT)
        val CALL_TO_DEFINED_EXTERNALLY_FROM_NON_EXTERNAL_DECLARATION by error<PsiElement>()
        val EXTERNAL_TYPE_EXTENDS_NON_EXTERNAL_TYPE by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<ConeKotlinType>("superType")
        }
        val NON_EXTERNAL_DECLARATION_IN_INAPPROPRIATE_FILE by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<ConeKotlinType>("type")
        }
    }

    val EXPORT by object : DiagnosticGroup("Export") {
        val NESTED_JS_EXPORT by error<KtElement>()
        val MULTIPLE_JS_EXPORT_DEFAULT_IN_ONE_FILE by error<KtElement>()
        val WRONG_JS_EXPORT_TARGET_VISIBILITY by warning<KtElement>()
        val WRONG_EXPORTED_DECLARATION by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<String>("kind")
        }
        val NOT_EXPORTED_OR_EXTERNAL_ACTUAL_DECLARATION_WHILE_EXPECT_IS_EXPORTED by error<KtElement>(PositioningStrategyKind.DECLARATION_SIGNATURE_OR_DEFAULT) {
            parameter<String>("fixSuggestion")
        }
    }

    val JSCODE by object : DiagnosticGroup("JsCode") {
        val JSCODE_ARGUMENT_NON_CONST_EXPRESSION by error<KtElement>()
    }

    val REFLECTION by object : DiagnosticGroup("Reflection") {
        val UNSUPPORTED_REFLECTION_API by error<KtElement>() {
            parameter<String>("unsupportedReflectionAPI")
        }
    }
}
