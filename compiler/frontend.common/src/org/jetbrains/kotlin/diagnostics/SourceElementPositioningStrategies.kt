/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("unused")

package org.jetbrains.kotlin.diagnostics

@Deprecated("Use `PositioningStrategyKind` instead.", ReplaceWith("PositioningStrategyKind"))
typealias SourceElementPositioningStrategy = PositioningStrategyKind

/**
 * The old names of [PositioningStrategyKinds].
 * It lets a compiler plugin compile both with this compiler and with a compiler that has no [PositioningStrategyKinds].
 *
 * It is an object and not a type alias, because a type alias gives no access to the nested objects of [PositioningStrategyKinds].
 * See KT-34281.
 */
@Deprecated("Use `PositioningStrategyKinds` instead.", ReplaceWith("PositioningStrategyKinds"))
object SourceElementPositioningStrategies {
    val DEFAULT: PositioningStrategyKind get() = PositioningStrategyKinds.DEFAULT
    val SYNTAX_ERROR: PositioningStrategyKind get() = PositioningStrategyKinds.SYNTAX_ERROR
    val VAL_OR_VAR_NODE: PositioningStrategyKind get() = PositioningStrategyKinds.VAL_OR_VAR_NODE
    val FUN_INTERFACE: PositioningStrategyKind get() = PositioningStrategyKinds.FUN_INTERFACE
    val COMPANION_OBJECT: PositioningStrategyKind get() = PositioningStrategyKinds.COMPANION_OBJECT
    val SECONDARY_CONSTRUCTOR_DELEGATION_CALL: PositioningStrategyKind get() = PositioningStrategyKinds.SECONDARY_CONSTRUCTOR_DELEGATION_CALL
    val DECLARATION_RETURN_TYPE: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_RETURN_TYPE
    val CONTEXT_KEYWORD: PositioningStrategyKind get() = PositioningStrategyKinds.CONTEXT_KEYWORD
    val DECLARATION_NAME: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_NAME
    val DECLARATION_NAME_ONLY: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_NAME_ONLY
    val DECLARATION_SIGNATURE: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_SIGNATURE
    val CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS: PositioningStrategyKind get() = PositioningStrategyKinds.CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS
    val DECLARATION_SIGNATURE_OR_DEFAULT: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_SIGNATURE_OR_DEFAULT
    val VISIBILITY_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.VISIBILITY_MODIFIER
    val MODALITY_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.MODALITY_MODIFIER
    val ABSTRACT_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.ABSTRACT_MODIFIER
    val OPEN_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.OPEN_MODIFIER
    val OVERRIDE_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.OVERRIDE_MODIFIER
    val PRIVATE_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.PRIVATE_MODIFIER
    val LATEINIT_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.LATEINIT_MODIFIER
    val VARIANCE_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.VARIANCE_MODIFIER
    val CONST_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.CONST_MODIFIER
    val INLINE_OR_VALUE_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.INLINE_OR_VALUE_MODIFIER
    val VALUE_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.VALUE_MODIFIER
    val INNER_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.INNER_MODIFIER
    val FUN_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.FUN_MODIFIER
    val SUSPEND_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.SUSPEND_MODIFIER
    val DATA_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.DATA_MODIFIER
    val EXPECT_ACTUAL_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.EXPECT_ACTUAL_MODIFIER
    val OBJECT_KEYWORD: PositioningStrategyKind get() = PositioningStrategyKinds.OBJECT_KEYWORD
    val OPERATOR: PositioningStrategyKind get() = PositioningStrategyKinds.OPERATOR
    val REFERENCE_OR_OPERATOR: PositioningStrategyKind get() = PositioningStrategyKinds.REFERENCE_OR_OPERATOR
    val PARAMETER_DEFAULT_VALUE: PositioningStrategyKind get() = PositioningStrategyKinds.PARAMETER_DEFAULT_VALUE
    val PARAMETERS_WITH_DEFAULT_VALUE: PositioningStrategyKind get() = PositioningStrategyKinds.PARAMETERS_WITH_DEFAULT_VALUE
    val PARAMETER_VARARG_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.PARAMETER_VARARG_MODIFIER
    val NAME_OF_NAMED_ARGUMENT: PositioningStrategyKind get() = PositioningStrategyKinds.NAME_OF_NAMED_ARGUMENT
    val VALUE_ARGUMENTS_LIST: PositioningStrategyKind get() = PositioningStrategyKinds.VALUE_ARGUMENTS_LIST
    val SUPERTYPES_LIST: PositioningStrategyKind get() = PositioningStrategyKinds.SUPERTYPES_LIST
    val DOT_BY_QUALIFIED: PositioningStrategyKind get() = PositioningStrategyKinds.DOT_BY_QUALIFIED
    val SELECTOR_BY_QUALIFIED: PositioningStrategyKind get() = PositioningStrategyKinds.SELECTOR_BY_QUALIFIED
    val REFERENCE_BY_QUALIFIED: PositioningStrategyKind get() = PositioningStrategyKinds.REFERENCE_BY_QUALIFIED
    val REFERENCED_NAME_BY_QUALIFIED: PositioningStrategyKind get() = PositioningStrategyKinds.REFERENCED_NAME_BY_QUALIFIED
    val RECEIVER_OF_DOT_QUALIFIED: PositioningStrategyKind get() = PositioningStrategyKinds.RECEIVER_OF_DOT_QUALIFIED
    val DEPRECATION: PositioningStrategyKind get() = PositioningStrategyKinds.DEPRECATION
    val WHEN_EXPRESSION: PositioningStrategyKind get() = PositioningStrategyKinds.WHEN_EXPRESSION
    val WHEN_GUARD: PositioningStrategyKind get() = PositioningStrategyKinds.WHEN_GUARD
    val IF_EXPRESSION: PositioningStrategyKind get() = PositioningStrategyKinds.IF_EXPRESSION
    val TRY_KEYWORD: PositioningStrategyKind get() = PositioningStrategyKinds.TRY_KEYWORD
    val ELSE_ENTRY: PositioningStrategyKind get() = PositioningStrategyKinds.ELSE_ENTRY
    val ARRAY_ACCESS: PositioningStrategyKind get() = PositioningStrategyKinds.ARRAY_ACCESS
    val SAFE_ACCESS: PositioningStrategyKind get() = PositioningStrategyKinds.SAFE_ACCESS
    val AS_TYPE: PositioningStrategyKind get() = PositioningStrategyKinds.AS_TYPE
    val USELESS_ELVIS: PositioningStrategyKind get() = PositioningStrategyKinds.USELESS_ELVIS
    val USELESS_ELVIS_LEFT: PositioningStrategyKind get() = PositioningStrategyKinds.USELESS_ELVIS_LEFT
    val RETURN_WITH_LABEL: PositioningStrategyKind get() = PositioningStrategyKinds.RETURN_WITH_LABEL
    val VARIABLE_INITIALIZER: PositioningStrategyKind get() = PositioningStrategyKinds.VARIABLE_INITIALIZER
    val WHOLE_ELEMENT: PositioningStrategyKind get() = PositioningStrategyKinds.WHOLE_ELEMENT
    val LONG_LITERAL_SUFFIX: PositioningStrategyKind get() = PositioningStrategyKinds.LONG_LITERAL_SUFFIX
    val REIFIED_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.REIFIED_MODIFIER
    val TYPE_PARAMETERS_LIST: PositioningStrategyKind get() = PositioningStrategyKinds.TYPE_PARAMETERS_LIST
    val FUNCTION_TYPE_RECEIVER: PositioningStrategyKind get() = PositioningStrategyKinds.FUNCTION_TYPE_RECEIVER
    val NAME_IDENTIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.NAME_IDENTIFIER
    val REDUNDANT_NULLABLE: PositioningStrategyKind get() = PositioningStrategyKinds.REDUNDANT_NULLABLE
    val QUESTION_MARK_BY_TYPE: PositioningStrategyKind get() = PositioningStrategyKinds.QUESTION_MARK_BY_TYPE
    val ANNOTATION_USE_SITE: PositioningStrategyKind get() = PositioningStrategyKinds.ANNOTATION_USE_SITE
    val IMPORT_LAST_NAME: PositioningStrategyKind get() = PositioningStrategyKinds.IMPORT_LAST_NAME
    val IMPORT_LAST_BUT_ONE_NAME: PositioningStrategyKind get() = PositioningStrategyKinds.IMPORT_LAST_BUT_ONE_NAME
    val SPREAD_OPERATOR: PositioningStrategyKind get() = PositioningStrategyKinds.SPREAD_OPERATOR
    val DECLARATION_WITH_BODY: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_WITH_BODY
    val COMMAS: PositioningStrategyKind get() = PositioningStrategyKinds.COMMAS
    val UNREACHABLE_CODE: PositioningStrategyKind get() = PositioningStrategyKinds.UNREACHABLE_CODE
    val ACTUAL_DECLARATION_NAME: PositioningStrategyKind get() = PositioningStrategyKinds.ACTUAL_DECLARATION_NAME
    val LABEL: PositioningStrategyKind get() = PositioningStrategyKinds.LABEL
    val NOT_SUPPORTED_IN_INLINE_MOST_RELEVANT: PositioningStrategyKind get() = PositioningStrategyKinds.NOT_SUPPORTED_IN_INLINE_MOST_RELEVANT
    val INLINE_PARAMETER_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.INLINE_PARAMETER_MODIFIER
    val INLINE_FUN_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.INLINE_FUN_MODIFIER
    val OPERATOR_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.OPERATOR_MODIFIER
    val INFIX_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.INFIX_MODIFIER
    val NON_FINAL_MODIFIER_OR_NAME: PositioningStrategyKind get() = PositioningStrategyKinds.NON_FINAL_MODIFIER_OR_NAME
    val ENUM_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.ENUM_MODIFIER
    val FIELD_KEYWORD: PositioningStrategyKind get() = PositioningStrategyKinds.FIELD_KEYWORD
    val TAILREC_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.TAILREC_MODIFIER
    val EXTERNAL_MODIFIER: PositioningStrategyKind get() = PositioningStrategyKinds.EXTERNAL_MODIFIER
    val PROPERTY_DELEGATE: PositioningStrategyKind get() = PositioningStrategyKinds.PROPERTY_DELEGATE
    val IMPORT_ALIAS: PositioningStrategyKind get() = PositioningStrategyKinds.IMPORT_ALIAS
    val DECLARATION_START_TO_NAME: PositioningStrategyKind get() = PositioningStrategyKinds.DECLARATION_START_TO_NAME
    val DELEGATED_SUPERTYPE_BY_KEYWORD: PositioningStrategyKind get() = PositioningStrategyKinds.DELEGATED_SUPERTYPE_BY_KEYWORD
    val PROPERTY_DELEGATE_BY_KEYWORD: PositioningStrategyKind get() = PositioningStrategyKinds.PROPERTY_DELEGATE_BY_KEYWORD
    val CALL_ELEMENT_WITH_DOT: PositioningStrategyKind get() = PositioningStrategyKinds.CALL_ELEMENT_WITH_DOT
    val TYPEALIAS_TYPE_REFERENCE: PositioningStrategyKind get() = PositioningStrategyKinds.TYPEALIAS_TYPE_REFERENCE
    val SUPERTYPE_INITIALIZED_IN_EXPECTED_CLASS_DIAGNOSTIC: PositioningStrategyKind get() = PositioningStrategyKinds.SUPERTYPE_INITIALIZED_IN_EXPECTED_CLASS_DIAGNOSTIC
    val TYPE_ARGUMENT_LIST_OR_SELF: PositioningStrategyKind get() = PositioningStrategyKinds.TYPE_ARGUMENT_LIST_OR_SELF
    val TYPE_ARGUMENT_LIST_OR_WITHOUT_RECEIVER: PositioningStrategyKind get() = PositioningStrategyKinds.TYPE_ARGUMENT_LIST_OR_WITHOUT_RECEIVER
    val PACKAGE_DIRECTIVE_NAME_EXPRESSION: PositioningStrategyKind get() = PositioningStrategyKinds.PACKAGE_DIRECTIVE_NAME_EXPRESSION
    val OUTERMOST_PARENTHESES_IN_ASSIGNMENT_LHS: PositioningStrategyKind get() = PositioningStrategyKinds.OUTERMOST_PARENTHESES_IN_ASSIGNMENT_LHS
    val DESTRUCTURING_DECLARATION_ENTRIES: PositioningStrategyKind get() = PositioningStrategyKinds.DESTRUCTURING_DECLARATION_ENTRIES
}
