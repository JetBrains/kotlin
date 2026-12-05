/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp

import com.intellij.platform.syntax.LazyParser
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.SyntaxElementTypeSet
import com.intellij.platform.syntax.asSyntaxElementTypeSet
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.annotations.ApiStatus
import org.jetbrains.kotlin.kmp.parser.KotlinBlockLazyParser
import org.jetbrains.kotlin.kmp.parser.KotlinLambdaLazyParser
import org.jetbrains.kotlin.syntax.BasicSyntaxElementTypeIds
import org.jetbrains.kotlin.syntax.BasicSyntaxElementTypeIds.NO_ID
import org.jetbrains.kotlin.syntax.KDocSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KDocSyntaxTokenIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxIdSets
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.SYNTAX_ELEMENT_TYPES_COUNT
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.syntax.SyntaxIdSet

/**
 * All syntax element types of the KMP parse tree: the basic ones provided by the platform, Kotlin tokens and node types,
 * and KDoc tokens and node types (prefixed with `KDOC_`).
 *
 * Every element type is registered with its ID from `core:language.syntax`, see [syntaxId].
 */
@ApiStatus.Experimental
object KotlinSyntaxElementTypes {
    /**
     * Maps [SyntaxElementType.index] to the syntax ID. It's declared first because the element types below are registered in it.
     */
    private var indexToId: IntArray = IntArray(SYNTAX_ELEMENT_TYPES_COUNT) { NO_ID }
    private val idToElementType: Array<SyntaxElementType?> = arrayOfNulls(SYNTAX_ELEMENT_TYPES_COUNT)
    private val singleValueTokenTypes: MutableList<SyntaxElementType> = mutableListOf()
    private val nodeTypes: MutableList<SyntaxElementType> = mutableListOf()

    // region Basic element types provided by the platform

    val WHITE_SPACE: SyntaxElementType = register(BasicSyntaxElementTypeIds.WHITE_SPACE, SyntaxTokenTypes.WHITE_SPACE)
    val BAD_CHARACTER: SyntaxElementType = register(BasicSyntaxElementTypeIds.BAD_CHARACTER, SyntaxTokenTypes.BAD_CHARACTER)
    val ERROR_ELEMENT: SyntaxElementType = register(BasicSyntaxElementTypeIds.ERROR_ELEMENT, SyntaxTokenTypes.ERROR_ELEMENT).also { nodeTypes.add(it) }

    // endregion

    // region Kotlin tokens

    private val softKeywordsAndModifiers: MutableList<SyntaxElementType> = mutableListOf()
    private val hardKeywordsAndModifiers: MutableList<SyntaxElementType> = mutableListOf()
    private val allModifiers: MutableList<SyntaxElementType> = mutableListOf()

    val EOF: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EOF, "EOF", singleValue = false)

    val RESERVED: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.RESERVED, "RESERVED", singleValue = false)

    val BLOCK_COMMENT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.BLOCK_COMMENT, "BLOCK_COMMENT", singleValue = false)
    val EOL_COMMENT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EOL_COMMENT, "EOL_COMMENT", singleValue = false)
    val SHEBANG_COMMENT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.SHEBANG_COMMENT, "SHEBANG_COMMENT", singleValue = false)

    val DOC_COMMENT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DOC_COMMENT, "KDoc", singleValue = false)

    val INTEGER_LITERAL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.INTEGER_LITERAL, "INTEGER_LITERAL", singleValue = false)
    val FLOAT_LITERAL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.FLOAT_LITERAL, "FLOAT_CONSTANT", singleValue = false)
    val CHARACTER_LITERAL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.CHARACTER_LITERAL, "CHARACTER_LITERAL", singleValue = false)

    val INTERPOLATION_PREFIX: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.INTERPOLATION_PREFIX, "INTERPOLATION_PREFIX", singleValue = false)
    val CLOSING_QUOTE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.CLOSING_QUOTE, "CLOSING_QUOTE", singleValue = false)
    val OPEN_QUOTE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.OPEN_QUOTE, "OPEN_QUOTE", singleValue = false)
    val REGULAR_STRING_PART: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.REGULAR_STRING_PART, "REGULAR_STRING_PART", singleValue = false)
    val ESCAPE_SEQUENCE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.ESCAPE_SEQUENCE, "ESCAPE_SEQUENCE", singleValue = false)
    val SHORT_TEMPLATE_ENTRY_START: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.SHORT_TEMPLATE_ENTRY_START, "SHORT_TEMPLATE_ENTRY_START", singleValue = false)
    val LONG_TEMPLATE_ENTRY_START: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LONG_TEMPLATE_ENTRY_START, "LONG_TEMPLATE_ENTRY_START", singleValue = false)
    val LONG_TEMPLATE_ENTRY_END: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LONG_TEMPLATE_ENTRY_END, "LONG_TEMPLATE_ENTRY_END", singleValue = false)
    val DANGLING_NEWLINE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DANGLING_NEWLINE, "DANGLING_NEWLINE", singleValue = false)

    val PACKAGE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.PACKAGE_KEYWORD, "package", soft = false, modifier = false)
    val AS_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.AS_KEYWORD, "as", soft = false, modifier = false)
    val TYPE_ALIAS_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.TYPE_ALIAS_KEYWORD, "typealias", soft = false, modifier = false)
    val CLASS_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CLASS_KEYWORD, "class", soft = false, modifier = false)
    val THIS_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.THIS_KEYWORD, "this", soft = false, modifier = false)
    val SUPER_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.SUPER_KEYWORD, "super", soft = false, modifier = false)
    val VAL_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.VAL_KEYWORD, "val", soft = false, modifier = false)
    val VAR_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.VAR_KEYWORD, "var", soft = false, modifier = false)

    val FUN_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FUN_MODIFIER, "fun", soft = false, modifier = true)

    val FOR_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FOR_KEYWORD, "for", soft = false, modifier = false)
    val NULL_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.NULL_KEYWORD, "null", soft = false, modifier = false)
    val TRUE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.TRUE_KEYWORD, "true", soft = false, modifier = false)
    val FALSE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FALSE_KEYWORD, "false", soft = false, modifier = false)
    val IS_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.IS_KEYWORD, "is", soft = false, modifier = false)

    val IN_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.IN_MODIFIER, "in", soft = false, modifier = true)

    val THROW_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.THROW_KEYWORD, "throw", soft = false, modifier = false)
    val RETURN_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.RETURN_KEYWORD, "return", soft = false, modifier = false)
    val BREAK_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.BREAK_KEYWORD, "break", soft = false, modifier = false)
    val CONTINUE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CONTINUE_KEYWORD, "continue", soft = false, modifier = false)
    val OBJECT_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.OBJECT_KEYWORD, "object", soft = false, modifier = false)
    val IF_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.IF_KEYWORD, "if", soft = false, modifier = false)
    val TRY_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.TRY_KEYWORD, "try", soft = false, modifier = false)
    val ELSE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ELSE_KEYWORD, "else", soft = false, modifier = false)
    val WHILE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.WHILE_KEYWORD, "while", soft = false, modifier = false)
    val DO_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.DO_KEYWORD, "do", soft = false, modifier = false)
    val WHEN_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.WHEN_KEYWORD, "when", soft = false, modifier = false)
    val INTERFACE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.INTERFACE_KEYWORD, "interface", soft = false, modifier = false)

    // Reserved for future use:
    val TYPEOF_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.TYPEOF_KEYWORD, "typeof", soft = false, modifier = false)

    val AS_SAFE: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.AS_SAFE, "AS_SAFE", soft = false, modifier = false)

    val IDENTIFIER: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.IDENTIFIER, "IDENTIFIER", singleValue = false)

    val FIELD_IDENTIFIER: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.FIELD_IDENTIFIER, "FIELD_IDENTIFIER", singleValue = false)
    val LBRACKET: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LBRACKET, "LBRACKET", singleValue = true)
    val RBRACKET: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.RBRACKET, "RBRACKET", singleValue = true)
    val LBRACE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LBRACE, "LBRACE", singleValue = true)
    val RBRACE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.RBRACE, "RBRACE", singleValue = true)
    val LPAR: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LPAR, "LPAR", singleValue = true)
    val RPAR: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.RPAR, "RPAR", singleValue = true)
    val DOT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DOT, "DOT", singleValue = true)
    val PLUSPLUS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.PLUSPLUS, "PLUSPLUS", singleValue = true)
    val MINUSMINUS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.MINUSMINUS, "MINUSMINUS", singleValue = true)
    val MUL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.MUL, "MUL", singleValue = true)
    val PLUS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.PLUS, "PLUS", singleValue = true)
    val MINUS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.MINUS, "MINUS", singleValue = true)
    val EXCL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EXCL, "EXCL", singleValue = true)
    val DIV: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DIV, "DIV", singleValue = true)
    val PERC: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.PERC, "PERC", singleValue = true)
    val LT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LT, "LT", singleValue = true)
    val GT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.GT, "GT", singleValue = true)
    val LTEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.LTEQ, "LTEQ", singleValue = true)
    val GTEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.GTEQ, "GTEQ", singleValue = true)
    val EQEQEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EQEQEQ, "EQEQEQ", singleValue = true)
    val ARROW: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.ARROW, "ARROW", singleValue = true)
    val DOUBLE_ARROW: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DOUBLE_ARROW, "DOUBLE_ARROW", singleValue = true)
    val EXCLEQEQEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EXCLEQEQEQ, "EXCLEQEQEQ", singleValue = true)
    val EQEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EQEQ, "EQEQ", singleValue = true)
    val EXCLEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EXCLEQ, "EXCLEQ", singleValue = true)
    val EXCLEXCL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EXCLEXCL, "EXCLEXCL", singleValue = true)
    val ANDAND: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.ANDAND, "ANDAND", singleValue = true)
    val AND: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.AND, "AND", singleValue = true)
    val OROR: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.OROR, "OROR", singleValue = true)
    val OR: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.OR, "OR", singleValue = true)
    val SAFE_ACCESS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.SAFE_ACCESS, "SAFE_ACCESS", singleValue = true)
    val ERROR_SAFE_ACCESS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.ERROR_SAFE_ACCESS, "ERROR_SAFE_ACCESS", singleValue = true)
    val ELVIS: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.ELVIS, "ELVIS", singleValue = true)
    val QUEST: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.QUEST, "QUEST", singleValue = true)
    val COLONCOLON: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.COLONCOLON, "COLONCOLON", singleValue = true)
    val COLON: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.COLON, "COLON", singleValue = true)
    val SEMICOLON: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.SEMICOLON, "SEMICOLON", singleValue = true)
    val DOUBLE_SEMICOLON: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DOUBLE_SEMICOLON, "DOUBLE_SEMICOLON", singleValue = true)
    val RANGE: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.RANGE, "RANGE", singleValue = true)
    val RANGE_UNTIL: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.RANGE_UNTIL, "RANGE_UNTIL", singleValue = true)
    val EQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EQ, "EQ", singleValue = true)
    val MULTEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.MULTEQ, "MULTEQ", singleValue = true)
    val DIVEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.DIVEQ, "DIVEQ", singleValue = true)
    val PERCEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.PERCEQ, "PERCEQ", singleValue = true)
    val PLUSEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.PLUSEQ, "PLUSEQ", singleValue = true)
    val MINUSEQ: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.MINUSEQ, "MINUSEQ", singleValue = true)

    val NOT_IN: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.NOT_IN, "NOT_IN", soft = false, modifier = false)
    val NOT_IS: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.NOT_IS, "NOT_IS", soft = false, modifier = false)

    val HASH: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.HASH, "HASH", singleValue = true)
    val AT: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.AT, "AT", singleValue = true)

    val COMMA: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.COMMA, "COMMA", singleValue = true)

    val EOL_OR_SEMICOLON: SyntaxElementType = registerToken(KotlinSyntaxTokenIds.EOL_OR_SEMICOLON, "EOL_OR_SEMICOLON", singleValue = false)

    val ALL_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ALL_KEYWORD, "all", soft = true, modifier = false)
    val FILE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FILE_KEYWORD, "file", soft = true, modifier = false)
    val FIELD_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FIELD_KEYWORD, "field", soft = true, modifier = false)
    val PROPERTY_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.PROPERTY_KEYWORD, "property", soft = true, modifier = false)
    val RECEIVER_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.RECEIVER_KEYWORD, "receiver", soft = true, modifier = false)
    val PARAM_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.PARAM_KEYWORD, "param", soft = true, modifier = false)
    val SETPARAM_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.SETPARAM_KEYWORD, "setparam", soft = true, modifier = false)
    val DELEGATE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.DELEGATE_KEYWORD, "delegate", soft = true, modifier = false)
    val IMPORT_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.IMPORT_KEYWORD, "import", soft = true, modifier = false)
    val WHERE_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.WHERE_KEYWORD, "where", soft = true, modifier = false)
    val BY_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.BY_KEYWORD, "by", soft = true, modifier = false)
    val GET_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.GET_KEYWORD, "get", soft = true, modifier = false)
    val SET_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.SET_KEYWORD, "set", soft = true, modifier = false)
    val CONSTRUCTOR_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CONSTRUCTOR_KEYWORD, "constructor", soft = true, modifier = false)
    val INIT_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.INIT_KEYWORD, "init", soft = true, modifier = false)
    val CONTEXT_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CONTEXT_KEYWORD, "context", soft = true, modifier = false)
    val CONTRACT_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CONTRACT_KEYWORD, "contract", soft = true, modifier = false)

    val ABSTRACT_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ABSTRACT_MODIFIER, "abstract", soft = true, modifier = true)
    val ENUM_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ENUM_MODIFIER, "enum", soft = true, modifier = true)
    val OPEN_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.OPEN_MODIFIER, "open", soft = true, modifier = true)
    val INNER_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.INNER_MODIFIER, "inner", soft = true, modifier = true)
    val OVERRIDE_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.OVERRIDE_MODIFIER, "override", soft = true, modifier = true)
    val PRIVATE_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.PRIVATE_MODIFIER, "private", soft = true, modifier = true)
    val PUBLIC_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.PUBLIC_MODIFIER, "public", soft = true, modifier = true)
    val INTERNAL_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.INTERNAL_MODIFIER, "internal", soft = true, modifier = true)
    val PROTECTED_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.PROTECTED_MODIFIER, "protected", soft = true, modifier = true)

    val CATCH_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CATCH_KEYWORD, "catch", soft = true, modifier = false)

    val OUT_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.OUT_MODIFIER, "out", soft = true, modifier = true)
    val VARARG_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.VARARG_MODIFIER, "vararg", soft = true, modifier = true)
    val REIFIED_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.REIFIED_MODIFIER, "reified", soft = true, modifier = true)

    val DYNAMIC_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.DYNAMIC_KEYWORD, "dynamic", soft = true, modifier = false)

    val COMPANION_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.COMPANION_MODIFIER, "companion", soft = true, modifier = true)
    val SEALED_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.SEALED_MODIFIER, "sealed", soft = true, modifier = true)

    val FINALLY_KEYWORD: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FINALLY_KEYWORD, "finally", soft = true, modifier = false)
    val FINAL_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.FINAL_MODIFIER, "final", soft = true, modifier = true)

    val LATEINIT_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.LATEINIT_MODIFIER, "lateinit", soft = true, modifier = true)

    val DATA_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.DATA_MODIFIER, "data", soft = true, modifier = true)
    val VALUE_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.VALUE_MODIFIER, "value", soft = true, modifier = true)
    val INLINE_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.INLINE_MODIFIER, "inline", soft = true, modifier = true)
    val NOINLINE_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.NOINLINE_MODIFIER, "noinline", soft = true, modifier = true)
    val TAILREC_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.TAILREC_MODIFIER, "tailrec", soft = true, modifier = true)
    val EXTERNAL_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.EXTERNAL_MODIFIER, "external", soft = true, modifier = true)
    val ANNOTATION_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ANNOTATION_MODIFIER, "annotation", soft = true, modifier = true)
    val CROSSINLINE_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CROSSINLINE_MODIFIER, "crossinline", soft = true, modifier = true)
    val OPERATOR_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.OPERATOR_MODIFIER, "operator", soft = true, modifier = true)
    val INFIX_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.INFIX_MODIFIER, "infix", soft = true, modifier = true)
    val ERROR_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ERROR_MODIFIER, "error", soft = true, modifier = true)

    val CONST_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.CONST_MODIFIER, "const", soft = true, modifier = true)

    val SUSPEND_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.SUSPEND_MODIFIER, "suspend", soft = true, modifier = true)

    val EXPECT_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.EXPECT_MODIFIER, "expect", soft = true, modifier = true)
    val ACTUAL_MODIFIER: SyntaxElementType = registerKeyword(KotlinSyntaxTokenIds.ACTUAL_MODIFIER, "actual", soft = true, modifier = true)

    val SOFT_KEYWORDS_AND_MODIFIERS: SyntaxElementTypeSet = softKeywordsAndModifiers.asSyntaxElementTypeSet()
    val HARD_KEYWORDS_AND_MODIFIERS: SyntaxElementTypeSet = hardKeywordsAndModifiers.asSyntaxElementTypeSet()

    /**
     * All the hard and soft keywords and modifiers, including the compound tokens `as?`, `!in` and `!is`.
     * A soft keyword has such a type only where it's parsed as a keyword, otherwise it's an identifier.
     */
    val KEYWORDS_AND_MODIFIERS: SyntaxElementTypeSet = (hardKeywordsAndModifiers + softKeywordsAndModifiers).asSyntaxElementTypeSet()
    val MODIFIERS: SyntaxElementTypeSet = allModifiers.asSyntaxElementTypeSet()

    val HARD_KEYWORDS_AND_MODIFIERS_MAP: Map<String, SyntaxElementType> = HARD_KEYWORDS_AND_MODIFIERS.associateBy { it.toString() }

    val SOFT_KEYWORDS_AND_MODIFIERS_MAP: Map<String, SyntaxElementType> = SOFT_KEYWORDS_AND_MODIFIERS.associateBy { it.toString() }

    fun getHardKeywordOrModifier(elementText: String?): SyntaxElementType? {
        return elementText?.let { HARD_KEYWORDS_AND_MODIFIERS_MAP[it] }
    }

    val TYPE_MODIFIER_KEYWORDS: SyntaxElementTypeSet = syntaxElementTypeSetOf(SUSPEND_MODIFIER)
    val TYPE_ARGUMENT_MODIFIER_KEYWORDS: SyntaxElementTypeSet = syntaxElementTypeSetOf(IN_MODIFIER, OUT_MODIFIER)
    val RESERVED_VALUE_PARAMETER_MODIFIER_KEYWORDS: SyntaxElementTypeSet = syntaxElementTypeSetOf(OUT_MODIFIER, VARARG_MODIFIER)

    val WHITESPACES: SyntaxElementTypeSet = KotlinSyntaxIdSets.WHITESPACES.toSyntaxElementTypeSet()

    /**
     * Don't add KDocTokens to COMMENTS SyntaxElementTypeSet, because it is used in KotlinParserDefinition.getCommentTokens(),
     * and therefore all COMMENTS tokens will be ignored by SyntaxBuilder.
     */
    val COMMENTS: SyntaxElementTypeSet = KotlinSyntaxIdSets.COMMENTS.toSyntaxElementTypeSet()
    val WHITE_SPACE_OR_COMMENT_BIT_SET: SyntaxElementTypeSet = KotlinSyntaxIdSets.WHITE_SPACE_OR_COMMENT_BIT_SET.toSyntaxElementTypeSet()

    val VAL_VAR: SyntaxElementTypeSet = KotlinSyntaxIdSets.VAL_VAR.toSyntaxElementTypeSet()

    // endregion

    // region Kotlin node types

    val FILE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FILE, "kotlin.FILE")

    val CLASS: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CLASS, "CLASS")
    val FUN: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FUNCTION, "FUNCTION")
    val PROPERTY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PROPERTY, "PROPERTY")
    val PROPERTY_ACCESSOR: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PROPERTY_ACCESSOR, "PROPERTY_ACCESSOR")
    val BACKING_FIELD: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BACKING_FIELD, "BACKING_FIELD")
    val TYPEALIAS: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPEALIAS, "TYPEALIAS")

    val ENUM_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ENUM_ENTRY, "ENUM_ENTRY")
    val OBJECT_DECLARATION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.OBJECT_DECLARATION, "OBJECT_DECLARATION")
    val CLASS_INITIALIZER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CLASS_INITIALIZER, "CLASS_INITIALIZER")
    val SECONDARY_CONSTRUCTOR: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SECONDARY_CONSTRUCTOR, "SECONDARY_CONSTRUCTOR")
    val PRIMARY_CONSTRUCTOR: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PRIMARY_CONSTRUCTOR, "PRIMARY_CONSTRUCTOR")

    val VALUE_PARAMETER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.VALUE_PARAMETER, "VALUE_PARAMETER")
    val VALUE_PARAMETER_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.VALUE_PARAMETER_LIST, "VALUE_PARAMETER_LIST")

    val TYPE_PARAMETER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_PARAMETER, "TYPE_PARAMETER")
    val TYPE_PARAMETER_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_PARAMETER_LIST, "TYPE_PARAMETER_LIST")

    val ANNOTATION_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ANNOTATION_ENTRY, "ANNOTATION_ENTRY")
    val ANNOTATION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ANNOTATION, "ANNOTATION")

    val ANNOTATION_TARGET: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ANNOTATION_TARGET, "ANNOTATION_TARGET")

    val CLASS_BODY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CLASS_BODY, "CLASS_BODY")

    val COMPANION_BLOCK: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.COMPANION_BLOCK, "COMPANION_BLOCK")

    val IMPORT_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.IMPORT_LIST, "IMPORT_LIST")

    val FILE_ANNOTATION_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FILE_ANNOTATION_LIST, "FILE_ANNOTATION_LIST")

    val IMPORT_DIRECTIVE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.IMPORT_DIRECTIVE, "IMPORT_DIRECTIVE")

    val IMPORT_ALIAS: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.IMPORT_ALIAS, "IMPORT_ALIAS")

    val PACKAGE_DIRECTIVE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PACKAGE_DIRECTIVE, "PACKAGE_DIRECTIVE")

    val MODIFIER_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.MODIFIER_LIST, "MODIFIER_LIST")

    val TYPE_CONSTRAINT_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_CONSTRAINT_LIST, "TYPE_CONSTRAINT_LIST")

    val TYPE_CONSTRAINT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_CONSTRAINT, "TYPE_CONSTRAINT")

    val NULLABLE_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.NULLABLE_TYPE, "NULLABLE_TYPE")

    val INTERSECTION_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.INTERSECTION_TYPE, "INTERSECTION_TYPE")
    val UNION_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.UNION_TYPE, "UNION_TYPE")

    val TYPE_REFERENCE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_REFERENCE, "TYPE_REFERENCE")

    val USER_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.USER_TYPE, "USER_TYPE")
    val DYNAMIC_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.DYNAMIC_TYPE, "DYNAMIC_TYPE")

    val FUNCTION_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FUNCTION_TYPE, "FUNCTION_TYPE")

    val TYPE_CODE_FRAGMENT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_CODE_FRAGMENT, "kotlin.TYPE_CODE_FRAGMENT")
    val EXPRESSION_CODE_FRAGMENT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.EXPRESSION_CODE_FRAGMENT, "kotlin.EXPRESSION_CODE_FRAGMENT")
    val BLOCK_CODE_FRAGMENT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BLOCK_CODE_FRAGMENT, "kotlin.BLOCK_CODE_FRAGMENT")

    val TYPE_PROJECTION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_PROJECTION, "TYPE_PROJECTION")

    val FUNCTION_TYPE_RECEIVER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FUNCTION_TYPE_RECEIVER, "FUNCTION_TYPE_RECEIVER")

    val REFERENCE_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.REFERENCE_EXPRESSION, "REFERENCE_EXPRESSION")
    val DOT_QUALIFIED_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.DOT_QUALIFIED_EXPRESSION, "DOT_QUALIFIED_EXPRESSION")
    val ENUM_ENTRY_SUPERCLASS_REFERENCE_EXPRESSION: SyntaxElementType =
        registerNodeType(KotlinSyntaxNodeTypeIds.ENUM_ENTRY_SUPERCLASS_REFERENCE_EXPRESSION, "ENUM_ENTRY_SUPERCLASS_REFERENCE_EXPRESSION")
    val TYPE_ARGUMENT_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TYPE_ARGUMENT_LIST, "TYPE_ARGUMENT_LIST")

    val VALUE_ARGUMENT_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.VALUE_ARGUMENT_LIST, "VALUE_ARGUMENT_LIST")

    val VALUE_ARGUMENT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.VALUE_ARGUMENT, "VALUE_ARGUMENT")

    val CONTRACT_EFFECT_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONTRACT_EFFECT_LIST, "CONTRACT_EFFECT_LIST")

    val CONTRACT_EFFECT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONTRACT_EFFECT, "CONTRACT_EFFECT")

    val LAMBDA_ARGUMENT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LAMBDA_ARGUMENT, "LAMBDA_ARGUMENT")

    val VALUE_ARGUMENT_NAME: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.VALUE_ARGUMENT_NAME, "VALUE_ARGUMENT_NAME")

    val SUPER_TYPE_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SUPER_TYPE_LIST, "SUPER_TYPE_LIST")

    val INITIALIZER_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.INITIALIZER_LIST, "INITIALIZER_LIST")

    val DELEGATED_SUPER_TYPE_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.DELEGATED_SUPER_TYPE_ENTRY, "DELEGATED_SUPER_TYPE_ENTRY")

    val SUPER_TYPE_CALL_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SUPER_TYPE_CALL_ENTRY, "SUPER_TYPE_CALL_ENTRY")
    val SUPER_TYPE_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SUPER_TYPE_ENTRY, "SUPER_TYPE_ENTRY")
    val CONSTRUCTOR_CALLEE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONSTRUCTOR_CALLEE, "CONSTRUCTOR_CALLEE")

    val CONTEXT_RECEIVER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONTEXT_RECEIVER, "CONTEXT_RECEIVER")
    val CONTEXT_PARAMETER_LIST: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONTEXT_PARAMETER_LIST, "CONTEXT_PARAMETER_LIST")

    val NULL: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.NULL, "NULL")
    val BOOLEAN_CONSTANT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BOOLEAN_CONSTANT, "BOOLEAN_CONSTANT")
    val FLOAT_CONSTANT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FLOAT_CONSTANT, "FLOAT_CONSTANT")
    val CHARACTER_CONSTANT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CHARACTER_CONSTANT, "CHARACTER_CONSTANT")
    val INTEGER_CONSTANT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.INTEGER_CONSTANT, "INTEGER_CONSTANT")
    val CLASS_LITERAL_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CLASS_LITERAL_EXPRESSION, "CLASS_LITERAL_EXPRESSION")
    val COLLECTION_LITERAL_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.COLLECTION_LITERAL_EXPRESSION, "COLLECTION_LITERAL_EXPRESSION")

    val STRING_TEMPLATE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.STRING_TEMPLATE, "STRING_TEMPLATE")

    val LONG_STRING_TEMPLATE_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LONG_STRING_TEMPLATE_ENTRY, "LONG_STRING_TEMPLATE_ENTRY")

    val SHORT_STRING_TEMPLATE_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SHORT_STRING_TEMPLATE_ENTRY, "SHORT_STRING_TEMPLATE_ENTRY")

    val LITERAL_STRING_TEMPLATE_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LITERAL_STRING_TEMPLATE_ENTRY, "LITERAL_STRING_TEMPLATE_ENTRY")

    val ESCAPE_STRING_TEMPLATE_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ESCAPE_STRING_TEMPLATE_ENTRY, "ESCAPE_STRING_TEMPLATE_ENTRY")

    val SCRIPT: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SCRIPT, "SCRIPT")

    val STRING_INTERPOLATION_PREFIX: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.STRING_INTERPOLATION_PREFIX, "STRING_INTERPOLATION_PREFIX")

    // End of Stub element types

    val DESTRUCTURING_DECLARATION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.DESTRUCTURING_DECLARATION, "DESTRUCTURING_DECLARATION")
    val DESTRUCTURING_DECLARATION_ENTRY: SyntaxElementType =
        registerNodeType(KotlinSyntaxNodeTypeIds.DESTRUCTURING_DECLARATION_ENTRY, "DESTRUCTURING_DECLARATION_ENTRY")
    val SCRIPT_INITIALIZER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SCRIPT_INITIALIZER, "SCRIPT_INITIALIZER")
    val PROPERTY_DELEGATE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PROPERTY_DELEGATE, "PROPERTY_DELEGATE")
    val CONSTRUCTOR_DELEGATION_CALL: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONSTRUCTOR_DELEGATION_CALL, "CONSTRUCTOR_DELEGATION_CALL")
    val CONSTRUCTOR_DELEGATION_REFERENCE: SyntaxElementType =
        registerNodeType(KotlinSyntaxNodeTypeIds.CONSTRUCTOR_DELEGATION_REFERENCE, "CONSTRUCTOR_DELEGATION_REFERENCE")

    val PARENTHESIZED: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PARENTHESIZED, "PARENTHESIZED")
    val RETURN: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.RETURN, "RETURN")
    val THROW: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.THROW, "THROW")
    val CONTINUE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONTINUE, "CONTINUE")
    val BREAK: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BREAK, "BREAK")
    val IF: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.IF, "IF")
    val CONDITION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CONDITION, "CONDITION")
    val THEN: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.THEN, "THEN")
    val ELSE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ELSE, "ELSE")
    val TRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.TRY, "TRY")
    val CATCH: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CATCH, "CATCH")
    val FINALLY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FINALLY, "FINALLY")
    val FOR: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FOR, "FOR")
    val WHILE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHILE, "WHILE")
    val DO_WHILE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.DO_WHILE, "DO_WHILE")
    val LOOP_RANGE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LOOP_RANGE, "LOOP_RANGE")
    val BODY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BODY, "BODY")

    val BLOCK: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BLOCK, "BLOCK", KotlinBlockLazyParser)
    val LAMBDA_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LAMBDA_EXPRESSION, "LAMBDA_EXPRESSION", KotlinLambdaLazyParser)
    val FUNCTION_LITERAL: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.FUNCTION_LITERAL, "FUNCTION_LITERAL")
    val ANNOTATED_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ANNOTATED_EXPRESSION, "ANNOTATED_EXPRESSION")
    val OPERATION_REFERENCE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.OPERATION_REFERENCE, "OPERATION_REFERENCE")
    val LABEL: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LABEL, "LABEL")
    val LABEL_QUALIFIER: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LABEL_QUALIFIER, "LABEL_QUALIFIER")

    val THIS_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.THIS_EXPRESSION, "THIS_EXPRESSION")
    val SUPER_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SUPER_EXPRESSION, "SUPER_EXPRESSION")
    val BINARY_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BINARY_EXPRESSION, "BINARY_EXPRESSION")
    val BINARY_WITH_TYPE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.BINARY_WITH_TYPE, "BINARY_WITH_TYPE")
    val IS_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.IS_EXPRESSION, "IS_EXPRESSION")
    val PREFIX_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.PREFIX_EXPRESSION, "PREFIX_EXPRESSION")
    val POSTFIX_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.POSTFIX_EXPRESSION, "POSTFIX_EXPRESSION")
    val LABELED_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.LABELED_EXPRESSION, "LABELED_EXPRESSION")
    val CALL_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.CALL_EXPRESSION, "CALL_EXPRESSION")
    val ARRAY_ACCESS_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ARRAY_ACCESS_EXPRESSION, "ARRAY_ACCESS_EXPRESSION")
    val INDICES: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.INDICES, "INDICES")
    val CALLABLE_REFERENCE_EXPRESSION: SyntaxElementType =
        registerNodeType(KotlinSyntaxNodeTypeIds.CALLABLE_REFERENCE_EXPRESSION, "CALLABLE_REFERENCE_EXPRESSION")
    val SAFE_ACCESS_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.SAFE_ACCESS_EXPRESSION, "SAFE_ACCESS_EXPRESSION")
    val ERROR_SAFE_ACCESS_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.ERROR_SAFE_ACCESS_EXPRESSION, "ERROR_SAFE_ACCESS_EXPRESSION")

    val OBJECT_LITERAL: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.OBJECT_LITERAL, "OBJECT_LITERAL")
    val WHEN: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHEN, "WHEN")
    val WHEN_ENTRY: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHEN_ENTRY, "WHEN_ENTRY")
    val WHEN_ENTRY_GUARD: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHEN_ENTRY_GUARD, "WHEN_ENTRY_GUARD")
    val WHEN_CONDITION_IN_RANGE: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHEN_CONDITION_IN_RANGE, "WHEN_CONDITION_IN_RANGE")
    val WHEN_CONDITION_IS_PATTERN: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHEN_CONDITION_IS_PATTERN, "WHEN_CONDITION_IS_PATTERN")
    val WHEN_CONDITION_EXPRESSION: SyntaxElementType = registerNodeType(KotlinSyntaxNodeTypeIds.WHEN_CONDITION_EXPRESSION, "WHEN_CONDITION_WITH_EXPRESSION")

    // endregion

    // region KDoc tokens

    val KDOC_START: SyntaxElementType = registerToken(KDocSyntaxTokenIds.START, "KDOC_START", singleValue = false)
    val KDOC_END: SyntaxElementType = registerToken(KDocSyntaxTokenIds.END, "KDOC_END", singleValue = false)
    val KDOC_LEADING_ASTERISK: SyntaxElementType = registerToken(KDocSyntaxTokenIds.LEADING_ASTERISK, "KDOC_LEADING_ASTERISK", singleValue = false)

    val KDOC_TEXT: SyntaxElementType = registerToken(KDocSyntaxTokenIds.TEXT, "KDOC_TEXT", singleValue = false)
    val KDOC_CODE_BLOCK_TEXT: SyntaxElementType = registerToken(KDocSyntaxTokenIds.CODE_BLOCK_TEXT, "KDOC_CODE_BLOCK_TEXT", singleValue = false)
    val KDOC_CODE_SPAN_TEXT: SyntaxElementType = registerToken(KDocSyntaxTokenIds.CODE_SPAN_TEXT, "KDOC_CODE_SPAN_TEXT", singleValue = false)

    val KDOC_TAG_NAME: SyntaxElementType = registerToken(KDocSyntaxTokenIds.TAG_NAME, "KDOC_TAG_NAME", singleValue = false)
    val KDOC_MARKDOWN_LINK: SyntaxElementType = registerToken(KDocSyntaxTokenIds.MARKDOWN_LINK, "KDOC_MARKDOWN_LINK", singleValue = false)
    val KDOC_MARKDOWN_ESCAPED_CHAR: SyntaxElementType = registerToken(KDocSyntaxTokenIds.MARKDOWN_ESCAPED_CHAR, "KDOC_MARKDOWN_ESCAPED_CHAR", singleValue = false)

    val KDOC_LPAR: SyntaxElementType = registerToken(KDocSyntaxTokenIds.KDOC_LPAR, "KDOC_LPAR", singleValue = false)
    val KDOC_RPAR: SyntaxElementType = registerToken(KDocSyntaxTokenIds.KDOC_RPAR, "KDOC_RPAR", singleValue = false)

    // endregion

    // region KDoc node types

    val KDOC_SECTION: SyntaxElementType = registerNodeType(KDocSyntaxNodeTypeIds.KDOC_SECTION, "KDOC_SECTION")
    val KDOC_TAG: SyntaxElementType = registerNodeType(KDocSyntaxNodeTypeIds.KDOC_TAG, "KDOC_TAG")
    val KDOC_NAME: SyntaxElementType = registerNodeType(KDocSyntaxNodeTypeIds.KDOC_NAME, "KDOC_NAME")

    // endregion

    /**
     * The tokens that always have the same text: punctuation, operators, keywords and modifiers
     * (unlike identifiers, literals, comments, etc.).
     */
    val SINGLE_VALUE_TOKENS: SyntaxElementTypeSet = singleValueTokenTypes.asSyntaxElementTypeSet()

    /**
     * All node types of Kotlin and KDoc, and [ERROR_ELEMENT], i.e., the types of the composite nodes of the parse tree
     * (unlike tokens, which are its leaves).
     * It's declared after all the node types because it's built from the registered ones.
     */
    private val NODE_TYPES: SyntaxElementTypeSet = nodeTypes.asSyntaxElementTypeSet()

    /**
     * Whether nodes of this type are produced by parser markers, i.e., it's one of [NODE_TYPES] and not a token.
     *
     * It's a member, so import it by name (`KotlinSyntaxElementTypes.isMarker`) to use it outside the object.
     */
    fun SyntaxElementType.isMarker(): Boolean = this in NODE_TYPES

    /**
     * The ID of the element type from `core:language.syntax`,
     * or [NO_ID] if it's `null` or isn't declared in [KotlinSyntaxElementTypes] (e.g., an external element type).
     *
     * It's a member, so import it by name (`KotlinSyntaxElementTypes.syntaxId`) to use it outside the object.
     */
    val SyntaxElementType?.syntaxId: SyntaxId
        get() {
            val index = this?.index ?: return NO_ID
            return if (index < indexToId.size) indexToId[index] else NO_ID
        }

    /**
     * Returns the element type declared in [KotlinSyntaxElementTypes] with the given [id],
     * or `null` if there is no such element type (e.g., for [NO_ID]).
     */
    fun getElementType(id: SyntaxId): SyntaxElementType? = idToElementType.getOrNull(id)

    /**
     * Converts the set of syntax IDs to the set of the element types that are registered with those IDs.
     * The element types must be registered before the call, i.e., declared above the set in [KotlinSyntaxElementTypes].
     */
    private fun SyntaxIdSet.toSyntaxElementTypeSet(): SyntaxElementTypeSet {
        return map { id -> requireNotNull(getElementType(id)) { "No element type is registered with the syntax ID $id yet" } }
            .asSyntaxElementTypeSet()
    }

    /**
     * Registers a keyword or modifier token and adds it to the corresponding sets
     * ([SOFT_KEYWORDS_AND_MODIFIERS] or [HARD_KEYWORDS_AND_MODIFIERS], and [MODIFIERS] if it's a [modifier]).
     */
    private fun registerKeyword(id: SyntaxId, name: String, soft: Boolean, modifier: Boolean): SyntaxElementType {
        return registerToken(id, name, singleValue = true).also {
            val keywordsAndModifiersList = if (soft) softKeywordsAndModifiers else hardKeywordsAndModifiers
            keywordsAndModifiersList.add(it)
            if (modifier) {
                allModifiers.add(it)
            }
        }
    }

    /**
     * Registers a token.
     * All tokens are registered by this function or by [registerKeyword], except the platform [WHITE_SPACE] and [BAD_CHARACTER].
     *
     * @param singleValue Whether the token always has the same text (e.g., punctuation or an operator);
     * such tokens are added to [SINGLE_VALUE_TOKENS].
     */
    private fun registerToken(id: SyntaxId, name: String, singleValue: Boolean): SyntaxElementType {
        return register(id, SyntaxElementType(name)).also {
            if (singleValue) {
                singleValueTokenTypes.add(it)
            }
        }
    }

    private fun registerNodeType(id: SyntaxId, name: String, lazyParser: LazyParser? = null): SyntaxElementType {
        return register(id, SyntaxElementType(name, lazyParser)).also { nodeTypes.add(it) }
    }

    /**
     * Associates [id] with an already existing [syntaxElementType], e.g., a platform one such as [SyntaxTokenTypes.WHITE_SPACE].
     */
    private fun register(id: SyntaxId, syntaxElementType: SyntaxElementType): SyntaxElementType {
        require(id in NO_ID + 1..<SYNTAX_ELEMENT_TYPES_COUNT) { "The id $id of $syntaxElementType is out of range. Fix the constant." }
        require(idToElementType[id] == null) { "The id $id of $syntaxElementType is already taken by ${idToElementType[id]}. Fix the constant." }
        idToElementType[id] = syntaxElementType

        // The indexes are assigned by the syntax library and are shared with the element types of other languages
        val index = syntaxElementType.index
        if (index >= indexToId.size) {
            val oldSize = indexToId.size
            indexToId = indexToId.copyOf(index + SYNTAX_ELEMENT_TYPES_COUNT).also { it.fill(NO_ID, fromIndex = oldSize) }
        }
        require(indexToId[index] == NO_ID) { "$syntaxElementType is already registered with id ${indexToId[index]}." }
        indexToId[index] = id
        return syntaxElementType
    }
}
