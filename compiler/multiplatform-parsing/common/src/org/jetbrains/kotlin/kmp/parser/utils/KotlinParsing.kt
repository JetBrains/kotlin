/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.parser.utils

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.SyntaxElementTypeSet
import com.intellij.platform.syntax.emptySyntaxElementTypeSet
import com.intellij.platform.syntax.parser.SyntaxTreeBuilder
import com.intellij.platform.syntax.parser.WhitespacesBinders
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.annotations.Contract
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.BREAK_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.CONTINUE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.CONTRACT_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.DO_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.FALSE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.FOR_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.FUN_MODIFIER
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.IF_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.NULL_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.OBJECT_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.RETURN_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.SUPER_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.THIS_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.THROW_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.TRUE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.TRY_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.WHEN_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.WHILE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds

internal class KotlinParsing private constructor(builder: SemanticWhitespaceAwareSyntaxBuilder, isTopLevel: Boolean, isLazy: Boolean) :
    AbstractKotlinParsing(builder, isLazy) {
    companion object {
        private val GT_COMMA_COLON_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.GT, KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.COLON)

        private val TOP_LEVEL_DECLARATION_FIRST = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.TYPE_ALIAS_KEYWORD, KotlinSyntaxElementTypes.INTERFACE_KEYWORD, KotlinSyntaxElementTypes.CLASS_KEYWORD, KotlinSyntaxElementTypes.OBJECT_KEYWORD,
            KotlinSyntaxElementTypes.FUN_MODIFIER, KotlinSyntaxElementTypes.VAL_KEYWORD, KotlinSyntaxElementTypes.VAR_KEYWORD, KotlinSyntaxElementTypes.PACKAGE_KEYWORD
        )
        private val TOP_LEVEL_DECLARATION_FIRST_SEMICOLON_SET =
            TOP_LEVEL_DECLARATION_FIRST + syntaxElementTypeSetOf(KotlinSyntaxElementTypes.SEMICOLON)
        private val LT_EQ_SEMICOLON_TOP_LEVEL_DECLARATION_FIRST_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LT, KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.SEMICOLON) + TOP_LEVEL_DECLARATION_FIRST
        private val DECLARATION_FIRST =
            TOP_LEVEL_DECLARATION_FIRST +
                    syntaxElementTypeSetOf(KotlinSyntaxElementTypes.INIT_KEYWORD, KotlinSyntaxElementTypes.GET_KEYWORD, KotlinSyntaxElementTypes.SET_KEYWORD, KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD)

        private val CLASS_NAME_RECOVERY_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LT, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.LBRACE) +
                    TOP_LEVEL_DECLARATION_FIRST

        private val TYPE_PARAMETER_GT_RECOVERY_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.WHERE_KEYWORD, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.GT)
        val PARAMETER_NAME_RECOVERY_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.VAL_KEYWORD, KotlinSyntaxElementTypes.VAR_KEYWORD)
        private val PACKAGE_NAME_RECOVERY_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.DOT, KotlinSyntaxElementTypes.EOL_OR_SEMICOLON)
        private val IMPORT_RECOVERY_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.AS_KEYWORD, KotlinSyntaxElementTypes.DOT, KotlinSyntaxElementTypes.EOL_OR_SEMICOLON)
        private val TYPE_REF_FIRST =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACKET, KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.HASH, KotlinSyntaxElementTypes.DYNAMIC_KEYWORD)
        private val LBRACE_RBRACE_TYPE_REF_FIRST_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE) +
                TYPE_REF_FIRST
        private val COLON_COMMA_LBRACE_RBRACE_TYPE_REF_FIRST_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE) + TYPE_REF_FIRST
        private val RECEIVER_TYPE_TERMINATORS = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.DOT, KotlinSyntaxElementTypes.SAFE_ACCESS, KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS)

        private val MODIFIER_WITHOUT_FUN = KotlinSyntaxElementTypes.MODIFIERS - KotlinSyntaxElementTypes.FUN_MODIFIER
        private val VALUE_PARAMETER_FIRST =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.LBRACKET, KotlinSyntaxElementTypes.VAL_KEYWORD, KotlinSyntaxElementTypes.VAR_KEYWORD) +
                    MODIFIER_WITHOUT_FUN
        private val LAMBDA_VALUE_PARAMETER_FIRST =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.LBRACKET) +
                    MODIFIER_WITHOUT_FUN

        private val SOFT_KEYWORDS_AT_MEMBER_START = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD, KotlinSyntaxElementTypes.INIT_KEYWORD)
        private val ANNOTATION_TARGETS = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.ALL_KEYWORD,
            KotlinSyntaxElementTypes.FILE_KEYWORD,
            KotlinSyntaxElementTypes.FIELD_KEYWORD,
            KotlinSyntaxElementTypes.GET_KEYWORD,
            KotlinSyntaxElementTypes.SET_KEYWORD,
            KotlinSyntaxElementTypes.PROPERTY_KEYWORD,
            KotlinSyntaxElementTypes.RECEIVER_KEYWORD,
            KotlinSyntaxElementTypes.PARAM_KEYWORD,
            KotlinSyntaxElementTypes.SETPARAM_KEYWORD,
            KotlinSyntaxElementTypes.DELEGATE_KEYWORD
        )
        private val ANNOTATION_TARGET_ERROR_MESSAGES: Map<SyntaxElementType, String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
            (ANNOTATION_TARGETS + KotlinSyntaxElementTypes.FILE_KEYWORD).associateWith { """Expecting "$it${KotlinSyntaxElementTypes.COLON}" prefix for $it annotations""" }
        }
        private val BLOCK_DOC_COMMENT_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.BLOCK_COMMENT, KotlinSyntaxElementTypes.DOC_COMMENT)
        private val SEMICOLON_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.SEMICOLON)
        private val COMMA_COLON_GT_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.GT)
        private val IDENTIFIER_RBRACKET_LBRACKET_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.RBRACKET, KotlinSyntaxElementTypes.LBRACKET)
        private val LBRACE_RBRACE_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE)
        private val NO_MODIFIERS_BEFORE_FOR_ENUM_ENTRY =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.SEMICOLON, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.LBRACE)
        private val VALUE_ARGS_RECOVERY_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.SEMICOLON, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.EOL_OR_SEMICOLON, KotlinSyntaxElementTypes.RBRACE)
        private val PROPERTY_NAME_FOLLOW_SET = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.COLON,
            KotlinSyntaxElementTypes.EQ,
            KotlinSyntaxElementTypes.LBRACE,
            KotlinSyntaxElementTypes.RBRACE,
            KotlinSyntaxElementTypes.SEMICOLON,
            KotlinSyntaxElementTypes.VAL_KEYWORD,
            KotlinSyntaxElementTypes.VAR_KEYWORD,
            KotlinSyntaxElementTypes.FUN_MODIFIER,
            KotlinSyntaxElementTypes.CLASS_KEYWORD
        )
        private val DESTRUCTURING_PROPERTY_NAME_FOLLOW_SET = PROPERTY_NAME_FOLLOW_SET - KotlinSyntaxElementTypes.VAL_VAR
        private val PROPERTY_NAME_FOLLOW_MULTI_DECLARATION_RECOVERY_SET =
            PROPERTY_NAME_FOLLOW_SET + PARAMETER_NAME_RECOVERY_SET
        private val PROPERTY_NAME_FOLLOW_FUNCTION_OR_PROPERTY_RECOVERY_SET =
            PROPERTY_NAME_FOLLOW_SET + LBRACE_RBRACE_SET + TOP_LEVEL_DECLARATION_FIRST
        private val IDENTIFIER_EQ_COLON_SEMICOLON_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.SEMICOLON)
        private val COMMA_RPAR_RBRACKET_COLON_EQ_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.RBRACKET, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.EQ)
        private val ACCESSOR_FIRST_OR_PROPERTY_END =
            KotlinSyntaxElementTypes.MODIFIERS +
                    syntaxElementTypeSetOf(
                        KotlinSyntaxElementTypes.AT,
                        KotlinSyntaxElementTypes.GET_KEYWORD,
                        KotlinSyntaxElementTypes.SET_KEYWORD,
                        KotlinSyntaxElementTypes.FIELD_KEYWORD,
                        KotlinSyntaxElementTypes.EOL_OR_SEMICOLON,
                        KotlinSyntaxElementTypes.RBRACE
                    )
        private val RPAR_IDENTIFIER_COLON_LBRACE_EQ_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.EQ)
        private val COMMA_COLON_RPAR_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.RPAR)
        private val RPAR_COLON_LBRACE_EQ_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.EQ)
        private val LBRACKET_LBRACE_RBRACE_LPAR_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACKET, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.LPAR)
        private val FUNCTION_NAME_FOLLOW_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LT, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.EQ)
        private val FUNCTION_NAME_RECOVERY_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LT, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.EQ) +
                    LBRACE_RBRACE_SET +
                    TOP_LEVEL_DECLARATION_FIRST
        private val VALUE_PARAMETERS_FOLLOW_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.SEMICOLON, KotlinSyntaxElementTypes.RPAR)
        private const val CONTEXT_PARAMETERS_IN_UNSUPPORTED_POSITION =
            "Context parameters are allowed only on functions and properties"
        private val CONTEXT_PARAMETERS_FOLLOW_SET = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.CLASS_KEYWORD,
            KotlinSyntaxElementTypes.INTERFACE_KEYWORD,
            KotlinSyntaxElementTypes.OBJECT_KEYWORD,
            KotlinSyntaxElementTypes.FUN_MODIFIER,
            KotlinSyntaxElementTypes.VAL_KEYWORD,
            KotlinSyntaxElementTypes.VAR_KEYWORD
        )
        private val LPAR_VALUE_PARAMETERS_FOLLOW_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LPAR) + VALUE_PARAMETERS_FOLLOW_SET
        private val LPAR_LBRACE_COLON_CONSTRUCTOR_KEYWORD_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD)
        private val definitelyOutOfReceiverSet =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.BY_KEYWORD) +
                    TOP_LEVEL_DECLARATION_FIRST
        private val EOL_OR_SEMICOLON_RBRACE_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EOL_OR_SEMICOLON, KotlinSyntaxElementTypes.RBRACE)
        private val CLASS_INTERFACE_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.CLASS_KEYWORD, KotlinSyntaxElementTypes.INTERFACE_KEYWORD)

        fun createForTopLevel(builder: SemanticWhitespaceAwareSyntaxBuilder): KotlinParsing {
            return KotlinParsing(builder, isTopLevel = true, isLazy = true)
        }

        fun createForTopLevelNonLazy(builder: SemanticWhitespaceAwareSyntaxBuilder): KotlinParsing {
            return KotlinParsing(builder, isTopLevel = true, isLazy = false)
        }

        private fun createForByClause(builder: SemanticWhitespaceAwareSyntaxBuilder, isLazy: Boolean): KotlinParsing {
            return KotlinParsing(SemanticWhitespaceAwareSyntaxBuilderForByClause(builder), false, isLazy)
        }

        val EXPRESSION_FIRST: SyntaxElementTypeSet = syntaxElementTypeSetOf( // Prefix
            KotlinSyntaxElementTypes.MINUS, KotlinSyntaxElementTypes.PLUS, KotlinSyntaxElementTypes.MINUSMINUS, KotlinSyntaxElementTypes.PLUSPLUS,
            KotlinSyntaxElementTypes.EXCL, KotlinSyntaxElementTypes.EXCLEXCL,  // Joining complex tokens makes it necessary to put EXCLEXCL here
            // Atomic

            KotlinSyntaxElementTypes.COLONCOLON,  // callable reference

            KotlinSyntaxElementTypes.LPAR,  // parenthesized
            // literal constant

            TRUE_KEYWORD, FALSE_KEYWORD,
            KotlinSyntaxElementTypes.INTERPOLATION_PREFIX, KotlinSyntaxElementTypes.OPEN_QUOTE,
            KotlinSyntaxElementTypes.INTEGER_LITERAL, KotlinSyntaxElementTypes.CHARACTER_LITERAL, KotlinSyntaxElementTypes.FLOAT_LITERAL,
            NULL_KEYWORD,

            KotlinSyntaxElementTypes.LBRACE,  // functionLiteral
            FUN_MODIFIER,  // expression function

            THIS_KEYWORD,  // this
            SUPER_KEYWORD,  // super

            IF_KEYWORD,  // if
            WHEN_KEYWORD,  // when
            TRY_KEYWORD,  // try
            OBJECT_KEYWORD,  // object
            // jump

            THROW_KEYWORD,
            RETURN_KEYWORD,
            CONTINUE_KEYWORD,
            BREAK_KEYWORD,  // loop

            FOR_KEYWORD,
            WHILE_KEYWORD,
            DO_KEYWORD,

            KotlinSyntaxElementTypes.IDENTIFIER,  // SimpleName

            KotlinSyntaxElementTypes.AT,  // Just for better recovery and maybe for annotations

            KotlinSyntaxElementTypes.LBRACKET // Collection literal expression
        )

        val EXPRESSION_FOLLOW: SyntaxElementTypeSet = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.EOL_OR_SEMICOLON, KotlinSyntaxElementTypes.ARROW, KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.RBRACKET
        )

        private val USER_TYPE_NAME_RECOVERY_SET: SyntaxElementTypeSet =
            EXPRESSION_FIRST + EXPRESSION_FOLLOW + DECLARATION_FIRST

        private val NO_MODIFIER_BEFORE_FOR_VALUE_PARAMETER =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.COLON, KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.RPAR)

        private val LAST_DOT_AFTER_RECEIVER_LPAR_PATTERN_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.QUEST, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.RPAR)

        private val LAST_DOT_AFTER_RECEIVER_NOT_LPAR_PATTERN_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LT, KotlinSyntaxElementTypes.DOT, KotlinSyntaxElementTypes.SAFE_ACCESS, KotlinSyntaxElementTypes.QUEST, KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS, KotlinSyntaxElementTypes.OR)

        private val ACCESSOR_BODY_EXPECTED_RECOVERY_SET by lazy(LazyThreadSafetyMode.PUBLICATION) {
            ACCESSOR_FIRST_OR_PROPERTY_END + syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.EQ)
        }

        private val SECONDARY_CONSTRUCTOR_RECOVERY_SET by lazy(LazyThreadSafetyMode.PUBLICATION) {
            VALUE_ARGS_RECOVERY_SET + syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COLON)
        }

        private val PROPERTY_GETTER_OR_SETTER_EXPECTED_RECOVERY_SET by lazy(LazyThreadSafetyMode.PUBLICATION) {
            DECLARATION_FIRST + syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EOL_OR_SEMICOLON, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE)
        }

        private val PROPERTY_COMPONENT_RECOVERY_SET by lazy(LazyThreadSafetyMode.PUBLICATION) {
            syntaxElementTypeSetOf(
                KotlinSyntaxElementTypes.RPAR,
                KotlinSyntaxElementTypes.COLON,
                KotlinSyntaxElementTypes.LBRACE,
                KotlinSyntaxElementTypes.RBRACE,
                KotlinSyntaxElementTypes.EQ,
                KotlinSyntaxElementTypes.EOL_OR_SEMICOLON
            )
        }

        private val TYPE_REF_CONTENTS_RECOVERY_SET by lazy(LazyThreadSafetyMode.PUBLICATION) {
            TOP_LEVEL_DECLARATION_FIRST +
                    syntaxElementTypeSetOf(
                        KotlinSyntaxElementTypes.EQ,
                        KotlinSyntaxElementTypes.COMMA,
                        KotlinSyntaxElementTypes.GT,
                        KotlinSyntaxElementTypes.RBRACKET,
                        KotlinSyntaxElementTypes.DOT,
                        KotlinSyntaxElementTypes.RPAR,
                        KotlinSyntaxElementTypes.RBRACE,
                        KotlinSyntaxElementTypes.LBRACE,
                        KotlinSyntaxElementTypes.SEMICOLON
                    )
        }

        private val USER_TYPE_RECOVERY_SET by lazy(LazyThreadSafetyMode.PUBLICATION) {
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE)
        }
    }

    private val expressionParsing: KotlinExpressionParsing = if (isTopLevel)
        KotlinExpressionParsing(builder, this, isLazy)
    else
        object : KotlinExpressionParsing(builder, this@KotlinParsing, isLazy) {
            override fun parseCallWithClosure(): Boolean {
                if ((builder as SemanticWhitespaceAwareSyntaxBuilderForByClause).stackSize > 0) {
                    return super.parseCallWithClosure()
                }
                return false
            }

            override fun create(builder: SemanticWhitespaceAwareSyntaxBuilder): KotlinParsing {
                return createForByClause(builder, isLazy)
            }
        }

    private val lastDotAfterReceiverLParPattern = FirstBefore(
        AtSet(RECEIVER_TYPE_TERMINATORS),
        object : AbstractTokenStreamPredicate() {
            override fun matching(topLevel: Boolean): Boolean {
                if (topLevel && atSetWithRemap(definitelyOutOfReceiverSet)) {
                    return true
                }
                return topLevel && !atSet(LAST_DOT_AFTER_RECEIVER_LPAR_PATTERN_SET)
            }
        }
    )

    private val lastDotAfterReceiverNotLParPattern = LastBefore(
        AtSet(RECEIVER_TYPE_TERMINATORS),
        object : AbstractTokenStreamPredicate() {
            override fun matching(topLevel: Boolean): Boolean {
                if (topLevel && (atSetWithRemap(definitelyOutOfReceiverSet) || at(KotlinSyntaxElementTypes.LPAR))) return true
                if (topLevel && atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)) {
                    return !LAST_DOT_AFTER_RECEIVER_NOT_LPAR_PATTERN_SET.contains(lookahead(1))
                }
                return false
            }
        })

    /*
     * [start] kotlinFile
     *   : preamble toplevelObject* [eof]
     *   ;
     */
    fun parseFile() {
        val fileMarker = mark()

        parsePreamble()

        while (!eof()) {
            parseTopLevelDeclaration()
        }

        checkUnclosedBlockComment()
        fileMarker.done(KotlinSyntaxElementTypes.FILE)
    }

    private fun checkUnclosedBlockComment() {
        if (BLOCK_DOC_COMMENT_SET.contains(builder.rawLookup(-1))) {
            val startOffset = builder.rawTokenTypeStart(-1)
            val endOffset = builder.rawTokenTypeStart(0)
            val tokenChars = builder.text.subSequence(startOffset, endOffset)
            if (!(tokenChars.length > 2 && tokenChars.subSequence(tokenChars.length - 2, tokenChars.length) == "*/")) {
                val marker = builder.mark()
                marker.error("Unclosed comment")
                marker.setCustomEdgeTokenBinders(WhitespacesBinders.greedyRightBinder(), null)
            }
        }
    }

    fun parseTypeCodeFragment() {
        val marker = mark()
        parseTypeRef()

        checkForUnexpectedSymbols()

        marker.done(KotlinSyntaxElementTypes.TYPE_CODE_FRAGMENT)
    }

    fun parseExpressionCodeFragment() {
        val marker = mark()
        expressionParsing.parseBlockLevelExpression()

        checkForUnexpectedSymbols()

        marker.done(KotlinSyntaxElementTypes.EXPRESSION_CODE_FRAGMENT)
    }

    fun parseBlockCodeFragment() {
        val marker = mark()
        val blockMarker = mark()

        if (at(KotlinSyntaxElementTypes.PACKAGE_KEYWORD) || atWithRemap(KotlinSyntaxElementTypes.IMPORT_KEYWORD)) {
            val err = mark()
            parsePreamble()
            err.error("Package directive and imports are forbidden in code fragments")
        }

        expressionParsing.parseStatements()

        checkForUnexpectedSymbols()

        blockMarker.done(KotlinSyntaxElementTypes.BLOCK)
        marker.done(KotlinSyntaxElementTypes.BLOCK_CODE_FRAGMENT)
    }

    fun parseLambdaExpression() {
        expressionParsing.parseFunctionLiteral(preferBlock = false, collapse = false)
    }

    fun parseBlockExpression() {
        parseBlock(collapse = false)
    }

    fun parseScript() {
        val fileMarker = mark()

        parsePreamble()

        val scriptMarker = mark()

        val blockMarker = mark()

        expressionParsing.parseStatements(isScriptTopLevel = true)

        checkForUnexpectedSymbols()

        blockMarker.done(KotlinSyntaxElementTypes.BLOCK)
        blockMarker.setCustomEdgeTokenBinders(PRECEDING_ALL_BINDER, TRAILING_ALL_BINDER)

        scriptMarker.done(KotlinSyntaxElementTypes.SCRIPT)
        scriptMarker.setCustomEdgeTokenBinders(PRECEDING_ALL_BINDER, TRAILING_ALL_BINDER)

        fileMarker.done(KotlinSyntaxElementTypes.FILE)
    }

    private fun checkForUnexpectedSymbols() {
        while (!eof()) {
            errorAndAdvance("Unexpected symbol")
        }
    }

    /*
     * preamble
     *   : fileAnnotationList? packageDirective? import*
     *   ;
     */
    private fun parsePreamble() {
        val firstEntry = mark()

        /*
         * fileAnnotationList
         *   : fileAnnotations*
         */
        parseFileAnnotationList(AnnotationParsingMode.FILE_ANNOTATIONS_BEFORE_PACKAGE)

        /*
         * packageDirective
         *   : modifiers "package" SimpleName{"."} SEMI?
         *   ;
         */
        var packageDirective = mark()
        parseModifierListWithoutContextParameters(emptySyntaxElementTypeSet())

        if (at(KotlinSyntaxElementTypes.PACKAGE_KEYWORD)) {
            advance() // PACKAGE_KEYWORD

            parsePackageName()

            firstEntry.drop()

            consumeIfSemicolon()

            packageDirective.done(KotlinSyntaxElementTypes.PACKAGE_DIRECTIVE)
        } else {
            // When package directive is omitted we should not report error on non-file annotations at the beginning of the file.
            // So, we rollback the parsing position and reparse file annotation list without report error on non-file annotations.
            firstEntry.rollbackTo()

            parseFileAnnotationList(AnnotationParsingMode.FILE_ANNOTATIONS_WHEN_PACKAGE_OMITTED)
            packageDirective = mark()
            packageDirective.done(KotlinSyntaxElementTypes.PACKAGE_DIRECTIVE)
            // Need to skip everything but shebang comment to allow comments at the start of the file to be bound to the first declaration.
            packageDirective.setCustomEdgeTokenBinders(BindFirstShebangWithWhitespaceOnly, null)
        }

        parseImportDirectives()
    }

    /* SimpleName{"."} */
    private fun parsePackageName() {
        var qualifiedExpression = mark()
        var simpleName = true
        while (true) {
            if (builder.newlineBeforeCurrentToken()) {
                errorWithRecovery("Package name must be a '.'-separated identifier list placed on a single line", PACKAGE_NAME_RECOVERY_SET)
                break
            }

            if (at(KotlinSyntaxElementTypes.DOT)) {
                advance() // DOT
                qualifiedExpression.error("Package name must be a '.'-separated identifier list")
                qualifiedExpression = mark()
                continue
            }

            val nsName = mark()
            val simpleNameFound =
                expectIdentifierWithRemap("Package name must be a '.'-separated identifier list", PACKAGE_NAME_RECOVERY_SET)
            if (simpleNameFound) {
                nsName.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
            } else {
                nsName.drop()
            }

            if (!simpleName) {
                val precedingMarker = qualifiedExpression.precede()
                qualifiedExpression.done(KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION)
                qualifiedExpression = precedingMarker
            }

            if (at(KotlinSyntaxElementTypes.DOT)) {
                advance() // DOT

                if (simpleName && !simpleNameFound) {
                    qualifiedExpression.drop()
                    qualifiedExpression = mark()
                } else {
                    simpleName = false
                }
            } else {
                break
            }
        }
        qualifiedExpression.drop()
    }

    /*
     * import
     *   : "import" SimpleName{"."} ("." "*" | "as" SimpleName)? SEMI?
     *   ;
     */
    private fun parseImportDirective() {
        require(atWithRemap(KotlinSyntaxElementTypes.IMPORT_KEYWORD))
        val importDirective = mark()
        advance() // IMPORT_KEYWORD

        if (closeImportWithErrorIfNewline(importDirective, null, "Expecting qualified name")) {
            return
        }

        if (!atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)) {
            val error = mark()
            skipUntil(syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EOL_OR_SEMICOLON))
            error.error("Expecting qualified name")
            importDirective.done(KotlinSyntaxElementTypes.IMPORT_DIRECTIVE)
            consumeIfSemicolon()
            return
        }

        var qualifiedName = mark()
        var reference = mark()
        advance() // IDENTIFIER
        reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)

        while (at(KotlinSyntaxElementTypes.DOT) && lookahead(1) !== KotlinSyntaxElementTypes.MUL) {
            advance() // DOT

            if (closeImportWithErrorIfNewline(importDirective, null, "Import must be placed on a single line")) {
                qualifiedName.drop()
                return
            }

            reference = mark()
            if (expectIdentifierWithRemap("Qualified name must be a '.'-separated identifier list", IMPORT_RECOVERY_SET)) {
                reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
            } else {
                reference.drop()
            }

            val precede = qualifiedName.precede()
            qualifiedName.done(KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION)
            qualifiedName = precede
        }
        qualifiedName.drop()

        if (at(KotlinSyntaxElementTypes.DOT)) {
            advance() // DOT
            require(at(KotlinSyntaxElementTypes.MUL))
            advance() // MUL
            if (at(KotlinSyntaxElementTypes.AS_KEYWORD)) {
                val asMark = mark()
                advance() // AS_KEYWORD
                if (closeImportWithErrorIfNewline(importDirective, null, "Expecting identifier")) {
                    asMark.drop()
                    return
                }
                consumeIfWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)
                asMark.done(KotlinSyntaxElementTypes.IMPORT_ALIAS)
                asMark.precede().error("Cannot rename all imported items to one identifier")
            }
        }
        if (at(KotlinSyntaxElementTypes.AS_KEYWORD)) {
            val alias = mark()
            advance() // AS_KEYWORD
            if (closeImportWithErrorIfNewline(importDirective, alias, "Expecting identifier")) {
                return
            }
            expectIdentifierWithRemap("Expecting identifier", SEMICOLON_SET)
            alias.done(KotlinSyntaxElementTypes.IMPORT_ALIAS)
        }
        consumeIfSemicolon()
        importDirective.done(KotlinSyntaxElementTypes.IMPORT_DIRECTIVE)
        importDirective.setCustomEdgeTokenBinders(null, TrailingCommentsBinder)
    }

    private fun closeImportWithErrorIfNewline(
        importDirective: SyntaxTreeBuilder.Marker,
        importAlias: SyntaxTreeBuilder.Marker?,
        errorMessage: String,
    ): Boolean {
        if (builder.newlineBeforeCurrentToken()) {
            importAlias?.done(KotlinSyntaxElementTypes.IMPORT_ALIAS)
            error(errorMessage)
            importDirective.done(KotlinSyntaxElementTypes.IMPORT_DIRECTIVE)
            return true
        }
        return false
    }

    private fun parseImportDirectives() {
        val importList = mark()
        if (!atWithRemap(KotlinSyntaxElementTypes.IMPORT_KEYWORD)) {
            // this is necessary to allow comments at the start of the file to be bound to the first declaration
            importList.setCustomEdgeTokenBinders(DoNotBindAnything, null)
        }
        while (atWithRemap(KotlinSyntaxElementTypes.IMPORT_KEYWORD)) {
            parseImportDirective()
        }
        importList.done(KotlinSyntaxElementTypes.IMPORT_LIST)
    }

    /*
     * toplevelObject
     *   : package
     *   : class
     *   : extension
     *   : function
     *   : property
     *   : typeAlias
     *   : object
     *   ;
     */
    private fun parseTopLevelDeclaration() {
        if (at(KotlinSyntaxElementTypes.SEMICOLON)) {
            advance() // SEMICOLON
            return
        }
        val decl = mark()

        val detector = ModifierDetector()
        parseModifierList(detector, emptySyntaxElementTypeSet())

        var declType = parseCommonDeclaration(detector, NameParsingMode.REQUIRED, DeclarationParsingMode.MEMBER_OR_TOPLEVEL)

        if (declType == null && at(KotlinSyntaxElementTypes.LBRACE)) {
            error("Expecting a top level declaration")
            parseBlock()
            declType = KotlinSyntaxElementTypes.FUN
        }

        if (declType == null) {
            if (atWithRemap(KotlinSyntaxElementTypes.IMPORT_KEYWORD)) {
                error("imports are only allowed in the beginning of file")
                parseImportDirectives()
            } else {
                errorAndAdvance("Expecting a top level declaration")
            }
            decl.drop()
        } else {
            closeDeclarationWithCommentBinders(decl, declType, true)
        }
    }

    fun parseCommonDeclaration(
        detector: ModifierDetector,
        nameParsingModeForObject: NameParsingMode,
        declarationParsingMode: DeclarationParsingMode,
    ): SyntaxElementType? {
        when (tokenId) {
            KotlinSyntaxTokenIds.CLASS_KEYWORD,
            KotlinSyntaxTokenIds.INTERFACE_KEYWORD,
                -> return parseClass(
                detector.isEnumDetected, true, declarationParsingMode
            )
            KotlinSyntaxTokenIds.FUN_MODIFIER -> return parseFunction()
            KotlinSyntaxTokenIds.VAL_KEYWORD,
            KotlinSyntaxTokenIds.VAR_KEYWORD,
            KotlinSyntaxTokenIds.LPAR,
            KotlinSyntaxTokenIds.LBRACKET,
                -> if (atPropertyAfterModifierList()) return parseProperty(declarationParsingMode, detector, reparseAllowed = true)
            KotlinSyntaxTokenIds.TYPE_ALIAS_KEYWORD -> return parseTypeAlias()
            KotlinSyntaxTokenIds.OBJECT_KEYWORD -> {
                parseObject(nameParsingModeForObject, true, declarationParsingMode)
                return KotlinSyntaxElementTypes.OBJECT_DECLARATION
            }
            KotlinSyntaxTokenIds.IDENTIFIER -> if (detector.isEnumDetected && declarationParsingMode.canBeEnumUsedAsSoftKeyword) {
                return parseClass(enumClass = true, expectKindKeyword = false, declarationParsingMode)
            }
        }

        return null
    }

    /*
     * (modifier | annotation)*
     *
     * Parses the modifier list of a declaration that can't have context parameters, so its context parameter lists are errors
     */
    fun parseModifierListWithoutContextParameters(noModifiersBefore: SyntaxElementTypeSet): Boolean {
        return doParseModifierList(
            modifierDetector = null,
            modifierKeywords = KotlinSyntaxElementTypes.MODIFIERS,
            annotationParsingMode = AnnotationParsingMode.DEFAULT,
            noModifiersBefore = noModifiersBefore,
            contextParameterListsAreErrors = true,
        )
    }

    /*
     * annotation*
     *
     * The annotations of a `when` subject variable, which can't have context parameters, so its context parameter lists are errors
     */
    fun parseAnnotationsList(noModifiersBefore: SyntaxElementTypeSet) {
        doParseModifierList(
            modifierDetector = null,
            modifierKeywords = emptySyntaxElementTypeSet(),
            annotationParsingMode = AnnotationParsingMode.DEFAULT,
            noModifiersBefore = noModifiersBefore,
            contextParameterListsAreErrors = true,
        )
    }

    /**
     * (modifier | annotation)*
     *
     *
     * Feeds modifiers (not annotations) into the passed consumer if it is not null
     *
     * @param noModifiersBefore is a token set with elements indicating when met them
     * that the previous token must be parsed as an identifier rather than modifier
     *
     * @param localDeclaration is `true` if we are trying to parse a local declaration
     */
    fun parseModifierList(modifierDetector: ModifierDetector?, noModifiersBefore: SyntaxElementTypeSet, localDeclaration: Boolean = false) {
        doParseModifierList(modifierDetector, KotlinSyntaxElementTypes.MODIFIERS, AnnotationParsingMode.DEFAULT, noModifiersBefore, localDeclaration)
    }

    private fun parseFunctionTypeValueParameterModifierList() {
        doParseModifierList(
            modifierDetector = null,
            modifierKeywords = KotlinSyntaxElementTypes.RESERVED_VALUE_PARAMETER_MODIFIER_KEYWORDS,
            annotationParsingMode = AnnotationParsingMode.NO_ANNOTATIONS_NO_CONTEXT,
            noModifiersBefore = NO_MODIFIER_BEFORE_FOR_VALUE_PARAMETER
        )
    }

    private fun parseTypeModifierList() {
        doParseModifierList(
            modifierDetector = null,
            modifierKeywords = KotlinSyntaxElementTypes.TYPE_MODIFIER_KEYWORDS,
            annotationParsingMode = AnnotationParsingMode.TYPE_CONTEXT,
            noModifiersBefore = emptySyntaxElementTypeSet()
        )
    }

    private fun parseTypeArgumentModifierList() {
        doParseModifierList(
            null,
            KotlinSyntaxElementTypes.TYPE_ARGUMENT_MODIFIER_KEYWORDS,
            AnnotationParsingMode.NO_ANNOTATIONS_NO_CONTEXT,
            COMMA_COLON_GT_SET
        )
    }

    private fun doParseModifierListBody(
        modifierDetector: ModifierDetector?,
        modifierKeywords: SyntaxElementTypeSet,
        annotationParsingMode: AnnotationParsingMode,
        noModifiersBefore: SyntaxElementTypeSet,
        localDeclaration: Boolean,
        contextParameterListsAreErrors: Boolean,
    ): Boolean {
        var empty = true
        var beforeAnnotationMarker: SyntaxTreeBuilder.Marker?
        while (!eof()) {
            if (at(KotlinSyntaxElementTypes.AT) && annotationParsingMode.allowAnnotations) {
                beforeAnnotationMarker = mark()

                val isAnnotationParsed = parseAnnotationOrList(annotationParsingMode)

                if (!isAnnotationParsed && !annotationParsingMode.withSignificantWhitespaceBeforeArguments) {
                    beforeAnnotationMarker.rollbackTo()
                    // try parse again, but with significant whitespace
                    val newMode =
                        if (annotationParsingMode.allowContextList)
                            AnnotationParsingMode.WITH_SIGNIFICANT_WHITESPACE_BEFORE_ARGUMENTS
                        else
                            AnnotationParsingMode.WITH_SIGNIFICANT_WHITESPACE_BEFORE_ARGUMENTS_NO_CONTEXT
                    doParseModifierListBody(
                        modifierDetector, modifierKeywords, newMode, noModifiersBefore, localDeclaration, contextParameterListsAreErrors,
                    )
                    empty = false
                    break
                } else {
                    beforeAnnotationMarker.drop()
                }
            } else if (atWithRemap(KotlinSyntaxElementTypes.CONTEXT_KEYWORD) && annotationParsingMode.allowContextList && lookahead(1) === KotlinSyntaxElementTypes.LPAR) {
                val startOffset = builder.currentOffset
                var contextMarker = mark()
                // A parse with the context parameter lists as errors skips to the end of a list recorded by the first parse of
                // the modifier list or by the parse that remembered it, without parsing the list, which can nest declarations
                // in default values: the first parse fixes where the list ends, even if a token it remapped would make a later
                // parse recover differently. It parses the list to find its end if no parse recorded a list at this offset, as
                // for the modifier list of a position known to the caller, or if the recorded end isn't a token boundary after it.
                var endOffset = if (contextParameterListsAreErrors && modifierDetector != null) {
                    modifierDetector.getContextParameterListEndOffset(startOffset)
                } else {
                    -1
                }
                if (endOffset >= 0 && !advanceToContextParameterListEnd(endOffset)) {
                    contextMarker.rollbackTo()
                    contextMarker = mark()
                    endOffset = -1
                }
                if (endOffset < 0) {
                    if (!parseContextParameterList(false) && localDeclaration) {
                        // Rollback the entire context declaration to make it possible to prevent parsing of potential local declarations
                        // that in fact are not declarations (we are trying to parse declarations at first and statements as second).
                        contextMarker.rollbackTo()
                        break
                    }
                    endOffset = builder.currentOffset
                    if (contextParameterListsAreErrors) {
                        // Keep the tokens of the list, but not its context parameters, which have no meaning in this position
                        contextMarker.rollbackTo()
                        contextMarker = mark()
                        advanceToContextParameterListEnd(endOffset)
                    }
                }
                if (contextParameterListsAreErrors) {
                    contextMarker.error(CONTEXT_PARAMETERS_IN_UNSUPPORTED_POSITION)
                    modifierDetector?.contextParameterListRejected()
                } else {
                    contextMarker.drop()
                    modifierDetector?.contextParameterListParsed(startOffset, endOffset)
                }
            } else if (tryParseModifier(modifierDetector, noModifiersBefore, modifierKeywords)) {
                // modifier advanced
            } else {
                break
            }
            empty = false
        }

        return empty
    }

    private fun doParseModifierList(
        modifierDetector: ModifierDetector?,
        modifierKeywords: SyntaxElementTypeSet,
        annotationParsingMode: AnnotationParsingMode,
        noModifiersBefore: SyntaxElementTypeSet,
        localDeclaration: Boolean = false,
        contextParameterListsAreErrors: Boolean = false,
    ): Boolean {
        var list = mark()
        val startOffset = builder.currentOffset
        modifierDetector?.modifierListStarted(startOffset, noModifiersBefore, localDeclaration)

        val rememberedContextParameterLists = modifierDetector?.let { builder.getContextParameterListsOfRememberedModifierList() }

        var empty: Boolean
        if (contextParameterListsAreErrors) {
            // The caller knows that the modifier list belongs to a declaration that can't have context parameters
            empty = doParseModifierListBody(
                modifierDetector,
                modifierKeywords,
                annotationParsingMode,
                noModifiersBefore,
                localDeclaration,
                contextParameterListsAreErrors = true,
            )
        } else if (modifierDetector != null && rememberedContextParameterLists != null) {
            // Only the modifier lists of top-level, member and local declarations have a `ModifierDetector`.
            // This modifier list was parsed before a rollback, and its context parameter lists became errors. Start with them
            // as errors: if every parse of an enclosing modifier list parsed this one twice, the parsing time would double
            // with every such declaration nested in an annotation argument of another one. Skip to the remembered ends of the lists:
            // if every such parse parsed the lists again, it would parse every declaration nested in their default values.
            modifierDetector.contextParameterListsRemembered(rememberedContextParameterLists)
            empty = doParseModifierListBody(
                modifierDetector,
                modifierKeywords,
                annotationParsingMode,
                noModifiersBefore,
                localDeclaration,
                contextParameterListsAreErrors = true,
            )

            // Only `parseProperty` tells a destructuring declaration from a property, so it checks the list in that case
            if (!atDeclarationWithoutContextParametersAfterModifierList(modifierDetector, localDeclaration) &&
                !atPropertyAfterModifierList()
            ) {
                // No such declaration follows the modifier list this time: forget the list and parse it as for the first time
                list.rollbackTo()
                builder.forgetModifierListWithContextErrors(builder.currentOffset)
                return doParseModifierList(modifierDetector, modifierKeywords, annotationParsingMode, noModifiersBefore, localDeclaration)
            }
        } else {
            empty = doParseModifierListBody(
                modifierDetector,
                modifierKeywords,
                annotationParsingMode,
                noModifiersBefore,
                localDeclaration,
                contextParameterListsAreErrors = false,
            )

            // Context parameter lists are syntax errors on declarations that can't have context parameters. Only the tokens after
            // the modifier list tell whether the list belongs to such a declaration, so parse the modifier list again.
            // `parseProperty` does the same for a destructuring declaration.
            if (modifierDetector != null &&
                modifierDetector.hasContextParameterList &&
                atDeclarationWithoutContextParametersAfterModifierList(modifierDetector, localDeclaration)
            ) {
                list.rollbackTo()
                list = mark()
                empty = doParseModifierListBody(
                    modifierDetector,
                    modifierKeywords,
                    annotationParsingMode,
                    noModifiersBefore,
                    localDeclaration,
                    contextParameterListsAreErrors = true,
                )

                // The second parse may not end at such a declaration if the first one remapped a token
                if (atDeclarationWithoutContextParametersAfterModifierList(modifierDetector, localDeclaration)) {
                    builder.rememberModifierListWithContextErrors(startOffset, modifierDetector.contextParameterListOffsets)
                }
            }
        }

        if (empty) {
            list.drop()
        } else {
            list.done(KotlinSyntaxElementTypes.MODIFIER_LIST)
            modifierDetector?.modifierListParsed(list)
        }
        return !empty
    }

    /**
     * Returns whether a declaration that can't have context parameters follows the parsed modifier list of a declaration:
     * a class, interface or object, including an enum class without the `class` keyword, which [parseCommonDeclaration]
     * parses as a class with an error, a type alias, or an initializer or a secondary constructor in a class body.
     * [parseProperty] checks destructuring declarations.
     */
    private fun atDeclarationWithoutContextParametersAfterModifierList(
        modifierDetector: ModifierDetector,
        localDeclaration: Boolean,
    ): Boolean = when (tokenId) {
        KotlinSyntaxTokenIds.CLASS_KEYWORD,
        KotlinSyntaxTokenIds.INTERFACE_KEYWORD,
        KotlinSyntaxTokenIds.OBJECT_KEYWORD,
        KotlinSyntaxTokenIds.TYPE_ALIAS_KEYWORD,
            -> true
        // An enum class without the `class` keyword isn't parsed in a local declaration,
        // see `DeclarationParsingMode.canBeEnumUsedAsSoftKeyword`. `atWithRemap` would remap the soft keywords.
        KotlinSyntaxTokenIds.IDENTIFIER -> when {
            localDeclaration -> false
            modifierDetector.isEnumDetected -> true
            else -> modifierDetector.isMemberDeclaration && builder.tokenText.let { text ->
                text == KotlinSyntaxElementTypes.INIT_KEYWORD.toString() || text == KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD.toString()
            }
        }
        // Remapped by an earlier parse
        KotlinSyntaxTokenIds.INIT_KEYWORD,
        KotlinSyntaxTokenIds.CONSTRUCTOR_KEYWORD,
            -> modifierDetector.isMemberDeclaration
        else -> false
    }

    /**
     * Returns whether [parseCommonDeclaration] parses a property or a destructuring declaration at the current token.
     */
    private fun atPropertyAfterModifierList(): Boolean = when (tokenId) {
        KotlinSyntaxTokenIds.VAL_KEYWORD,
        KotlinSyntaxTokenIds.VAR_KEYWORD,
            -> true
        // A destructuring declaration with `val` or `var` on each entry
        KotlinSyntaxTokenIds.LPAR,
        KotlinSyntaxTokenIds.LBRACKET,
            -> lookahead(1) in KotlinSyntaxElementTypes.VAL_VAR
        else -> false
    }

    /**
     * Advances to [endOffset], the recorded end of a context parameter list that starts at the current token, and returns
     * whether the end is the start of a token.
     */
    private fun advanceToContextParameterListEnd(endOffset: Int): Boolean {
        while (!eof() && builder.currentOffset < endOffset) {
            advance()
        }
        return builder.currentOffset == endOffset
    }

    private fun tryParseModifier(
        modifierDetector: ModifierDetector?,
        noModifiersBefore: SyntaxElementTypeSet,
        modifierKeywords: SyntaxElementTypeSet,
    ): Boolean {
        val marker = mark()

        if (atSetWithRemap(modifierKeywords)) {
            val lookahead = lookahead(1)

            if (at(KotlinSyntaxElementTypes.FUN_MODIFIER) && lookahead !== KotlinSyntaxElementTypes.INTERFACE_KEYWORD) {
                marker.rollbackTo()
                return false
            }

            if (lookahead != null && !noModifiersBefore.contains(lookahead)) {
                val tt = tt()
                modifierDetector?.consume(tt)
                advance() // MODIFIER
                marker.collapse(tt!!)
                return true
            }
        }

        marker.rollbackTo()
        return false
    }

    /**
     * ```
     * contextParameterList
     *   : "context" "(" (contextParameter{","})+ ")"
     * ```
     *
     * @return `false` if it encountered a syntax error or a context parameter without a name on a declaration,
     * as in `context(String) fun foo()`, and `true` otherwise.
     */
    private fun parseContextParameterList(inFunctionType: Boolean): Boolean {
        require(atWithRemap(KotlinSyntaxElementTypes.CONTEXT_KEYWORD))
        val contextParameterList = mark()
        advance() // CONTEXT_KEYWORD

        require(at(KotlinSyntaxElementTypes.LPAR))

        val noError: Boolean

        if (lookahead(1) === KotlinSyntaxElementTypes.RPAR) {
            advance() // LPAR
            error("Empty context parameter list")
            advance() // RPAR
            noError = false
        } else {
            // Treat a context parameter without a name on a declaration (the syntax of legacy context receivers) as an error,
            // But an outer caller decides if the entire list should be dropped:
            // If we're trying to parse a local declaration, we should drop it to prevent unexpected parsing of ahead declarations
            noError = valueParameterLoop(inFunctionType, CONTEXT_PARAMETERS_FOLLOW_SET) { parseContextParameter(inFunctionType) }
        }

        contextParameterList.done(KotlinSyntaxElementTypes.CONTEXT_PARAMETER_LIST)
        return noError
    }

    /**
     * ```
     * contextParameter
     *   : functionParameter
     *   : typeReference
     *   ;
     * ```
     *
     * @return `false` if it parsed a context parameter without a name on a declaration, and `true` otherwise.
     */
    private fun parseContextParameter(inFunctionType: Boolean): Boolean {
        if (tryParseValueParameter(true)) {
            return true
        }

        val contextParameter = mark()
        parseTypeRef()
        closeDeclarationWithCommentBinders(contextParameter, KotlinSyntaxElementTypes.VALUE_PARAMETER, false)
        return inFunctionType
    }

    /*
     * fileAnnotationList
     *   : ("[" "file:" annotationEntry+ "]")*
     *   ;
     */
    private fun parseFileAnnotationList(mode: AnnotationParsingMode) {
        if (!mode.isFileAnnotationParsingMode) {
            // TODO: Log error? (LOG.error("expected file annotation parsing mode, but:$mode"))
        }

        val fileAnnotationsList = mark()

        if (parseAnnotations(mode)) {
            fileAnnotationsList.done(KotlinSyntaxElementTypes.FILE_ANNOTATION_LIST)
        } else {
            fileAnnotationsList.drop()
        }
    }

    /*
     * annotations
     *   : (annotation | annotationList)*
     *   ;
     */
    fun parseAnnotations(mode: AnnotationParsingMode): Boolean {
        if (!parseAnnotationOrList(mode)) return false

        while (parseAnnotationOrList(mode)) {
            // do nothing
        }

        return true
    }

    /*
     * annotation
     *   : "@" (annotationUseSiteTarget ":")? unescapedAnnotation
     *   ;
     *
     * annotationList
     *   : "@" (annotationUseSiteTarget ":")? "[" unescapedAnnotation+ "]"
     *   ;
     *
     * annotationUseSiteTarget
     *   : "file"
     *   : "field"
     *   : "property"
     *   : "get"
     *   : "set"
     *   : "param"
     *   : "setparam"
     *   ;
     */
    private fun parseAnnotationOrList(mode: AnnotationParsingMode): Boolean {
        if (at(KotlinSyntaxElementTypes.AT)) {
            val nextRawToken = builder.rawLookup(1)
            var tokenToMatch = nextRawToken
            var isTargetedAnnotation = false

            if ((nextRawToken === KotlinSyntaxElementTypes.IDENTIFIER || ANNOTATION_TARGETS.contains(nextRawToken)) && lookahead(2) === KotlinSyntaxElementTypes.COLON) {
                tokenToMatch = lookahead(3)
                isTargetedAnnotation = true
            } else if (lookahead(1) === KotlinSyntaxElementTypes.COLON) {
                // recovery for "@:ann"
                isTargetedAnnotation = true
                tokenToMatch = lookahead(2)
            }

            // `parseAnnotation` remaps a use-site target to a keyword even if no colon follows it, and a rollback doesn't undo
            // the remap. The next parse of the same tokens must get to `parseAnnotation` again.
            if (!isTargetedAnnotation && ANNOTATION_TARGETS.contains(tokenToMatch)) {
                return parseAnnotation(mode)
            }

            return when (tokenToMatch.syntaxId) {
                KotlinSyntaxTokenIds.IDENTIFIER -> {
                    parseAnnotation(mode)
                }
                KotlinSyntaxTokenIds.LBRACKET -> {
                    parseAnnotationList(mode)
                }
                else -> {
                    if (isTargetedAnnotation) {
                        val advanceTokenCount = if (lookahead(1) === KotlinSyntaxElementTypes.COLON) {
                            2 // AT, COLON
                        } else {
                            3 // AT, (ANNOTATION TARGET KEYWORD), COLON
                        }
                        errorAndAdvance("Expected annotation identifier after ':'", advanceTokenCount)
                    } else {
                        errorAndAdvance("Expected annotation identifier after '@'", 1) // AT
                    }
                    true
                }
            }
        }

        return false
    }

    private fun parseAnnotationList(mode: AnnotationParsingMode): Boolean {
        require(at(KotlinSyntaxElementTypes.AT))
        val annotation = mark()

        builder.disableNewlines()

        advance() // AT

        if (!parseAnnotationTargetIfNeeded(mode)) {
            annotation.rollbackTo()
            builder.restoreNewlinesState()
            return false
        }

        require(at(KotlinSyntaxElementTypes.LBRACKET))
        advance() // LBRACKET

        if (!atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) && !at(KotlinSyntaxElementTypes.AT)) {
            error("Expecting a list of annotations")
        } else {
            while (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) || at(KotlinSyntaxElementTypes.AT)) {
                if (at(KotlinSyntaxElementTypes.AT)) {
                    errorAndAdvance("No '@' needed in annotation list") // AT
                    continue
                }

                parseAnnotation(AnnotationParsingMode.DEFAULT)
                while (at(KotlinSyntaxElementTypes.COMMA)) {
                    errorAndAdvance("No commas needed to separate annotations")
                }
            }
        }

        expect(KotlinSyntaxElementTypes.RBRACKET, "Expecting ']' to close the annotation list")
        builder.restoreNewlinesState()

        annotation.done(KotlinSyntaxElementTypes.ANNOTATION)
        return true
    }

    // Returns true if we should continue parse annotation
    private fun parseAnnotationTargetIfNeeded(mode: AnnotationParsingMode): Boolean {
        val expectedAnnotationTargetBeforeColon = "Expected annotation target before ':'"

        if (at(KotlinSyntaxElementTypes.COLON)) {
            // recovery for "@:ann"
            errorAndAdvance(expectedAnnotationTargetBeforeColon) // COLON
            return true
        }

        val targetKeyword = if (atSetWithRemap(ANNOTATION_TARGETS)) {
            builder.tokenType
        } else {
            null
        }
        if (mode == AnnotationParsingMode.FILE_ANNOTATIONS_WHEN_PACKAGE_OMITTED &&
            !(targetKeyword === KotlinSyntaxElementTypes.FILE_KEYWORD && lookahead(1) === KotlinSyntaxElementTypes.COLON)
        ) {
            return false
        }

        if (lookahead(1) === KotlinSyntaxElementTypes.COLON && targetKeyword == null && atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)) {
            // recovery for "@fil:ann"
            errorAndAdvance(expectedAnnotationTargetBeforeColon) // IDENTIFIER
            advance() // COLON
            return true
        }

        if (targetKeyword == null && mode.isFileAnnotationParsingMode) {
            parseAnnotationTarget(KotlinSyntaxElementTypes.FILE_KEYWORD)
        } else if (targetKeyword != null) {
            parseAnnotationTarget(targetKeyword)
        }

        return true
    }

    private fun parseAnnotationTarget(keyword: SyntaxElementType) {
        val marker = mark()

        if (!expectWithRemap(keyword)) {
            errorWithRecovery(ANNOTATION_TARGET_ERROR_MESSAGES.getValue(keyword), recoverySet = null)
            marker.drop()
        } else {
            marker.done(KotlinSyntaxElementTypes.ANNOTATION_TARGET)
        }

        if (!at(KotlinSyntaxElementTypes.COLON)) {
            errorWithRecovery(ANNOTATION_TARGET_ERROR_MESSAGES.getValue(keyword), IDENTIFIER_RBRACKET_LBRACKET_SET)
        } else {
            advance() // Skip COLON
        }
    }

    /*
     * annotation
     *   : "@" (annotationUseSiteTarget ":")? unescapedAnnotation
     *   ;
     *
     * unescapedAnnotation
     *   : SimpleName{"."} typeArguments? valueArguments?
     *   ;
     */
    private fun parseAnnotation(mode: AnnotationParsingMode): Boolean {
        require(
            atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) ||  // We have "@ann" or "@:ann" or "@ :ann", but not "@ ann"
                    // (it's guaranteed that call sites do not allow the latter case)
                    (at(KotlinSyntaxElementTypes.AT) && (!isNextRawTokenCommentOrWhitespace || lookahead(1) === KotlinSyntaxElementTypes.COLON))
        ) { "Invalid annotation prefix" }

        val annotation = mark()

        val atAt = at(KotlinSyntaxElementTypes.AT)
        if (atAt) {
            advance() // AT
        }

        if (atAt && !parseAnnotationTargetIfNeeded(mode)) {
            annotation.rollbackTo()
            return false
        }

        val reference = mark()
        val typeReference = mark()
        parseUserType()
        typeReference.done(KotlinSyntaxElementTypes.TYPE_REFERENCE)
        reference.done(KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE)

        parseTypeArgumentList()

        if (at(KotlinSyntaxElementTypes.LPAR) &&
            !KotlinSyntaxElementTypes.VAL_VAR.contains(lookahead(1)) &&
            !(KotlinSyntaxElementTypes.WHITE_SPACE_OR_COMMENT_BIT_SET.contains(builder.rawLookup(-1)) && mode.withSignificantWhitespaceBeforeArguments)
        ) {
            expressionParsing.parseValueArgumentList()

            /*
             * There are two problem cases relating to parsing of annotations on a functional type:
             *  - Annotation on a functional type was parsed correctly with the capture parentheses of the functional type,
             *      e.g. @Anno () -> Unit
             *                    ^ Parse error only here: Type expected
             *  - It wasn't parsed, e.g. @Anno (x: kotlin.Any) -> Unit
             *                                           ^ Parse error: Expecting ')'
             *
             * In both cases, parser should rollback to start parsing of annotation and tries parse it with significant whitespace.
             * A marker is set here which means that we must to rollback.
             */
            if (mode.typeContext && (lastToken !== KotlinSyntaxElementTypes.RPAR || at(KotlinSyntaxElementTypes.ARROW))) {
                annotation.done(KotlinSyntaxElementTypes.ANNOTATION_ENTRY)
                return false
            }
        }
        annotation.done(KotlinSyntaxElementTypes.ANNOTATION_ENTRY)

        return true
    }

    private val isNextRawTokenCommentOrWhitespace: Boolean
        get() = KotlinSyntaxElementTypes.WHITE_SPACE_OR_COMMENT_BIT_SET.contains(builder.rawLookup(1))

    enum class NameParsingMode {
        REQUIRED,
        ALLOWED,
        PROHIBITED
    }

    /*
     * class
     *   : modifiers ("class" | "interface") SimpleName
     *       typeParameters?
     *       primaryConstructor?
     *       (":" annotations delegationSpecifier{","})?
     *       typeConstraints
     *       (classBody? | enumClassBody)
     *   ;
     *
     * primaryConstructor
     *   : (modifiers "constructor")? ("(" functionParameter{","} ")")
     *   ;
     *
     * object
     *   : "object" SimpleName? primaryConstructor? ":" delegationSpecifier{","}? classBody?
     *   ;
     */
    private fun parseClassOrObject(
        isObject: Boolean,
        nameParsingMode: NameParsingMode,
        optionalBody: Boolean,
        enumClass: Boolean,
        expectKindKeyword: Boolean,
        declarationParsingMode: DeclarationParsingMode,
    ): SyntaxElementType {
        if (expectKindKeyword) {
            if (isObject) {
                require(at(KotlinSyntaxElementTypes.OBJECT_KEYWORD))
            } else {
                require(atSet(CLASS_INTERFACE_SET))
            }
            advance() // CLASS_KEYWORD, INTERFACE_KEYWORD or OBJECT_KEYWORD
        } else {
            require(enumClass) { "Currently classifiers without class/interface/object are only allowed for enums" }
            error("'class' keyword is expected after 'enum'")
        }

        if (nameParsingMode == NameParsingMode.REQUIRED) {
            expectIdentifierWithRemap("Name expected", CLASS_NAME_RECOVERY_SET)
        } else {
            require(isObject) { "Must be an object to be nameless" }
            if (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)) {
                if (nameParsingMode == NameParsingMode.PROHIBITED) {
                    errorAndAdvance("An object expression cannot bind a name")
                } else {
                    require(nameParsingMode == NameParsingMode.ALLOWED)
                    advance()
                }
            }
        }

        val typeParametersDeclared = parseTypeParameterList(TYPE_PARAMETER_GT_RECOVERY_SET)

        val beforeConstructorModifiers = mark()
        val primaryConstructorMarker = mark()
        val statementWithNewlineBeforeConstructorModifiers =
            declarationParsingMode != DeclarationParsingMode.MEMBER_OR_TOPLEVEL && builder.newlineBeforeCurrentToken()
        val hasConstructorModifiers = parseModifierListWithoutContextParameters(emptySyntaxElementTypeSet())

        // Some modifiers found, but no parentheses following: class has already ended, and we are looking at something else.
        // The same applies to local and script top-level classes if the modifiers start on a new line and aren't followed by
        // the `constructor` keyword because they likely belong to the next statement, e.g.
        //    class A
        //    error("")
        if (hasConstructorModifiers &&
            (!atSetWithRemap(LPAR_LBRACE_COLON_CONSTRUCTOR_KEYWORD_SET) ||
                    statementWithNewlineBeforeConstructorModifiers && !atWithRemap(KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD))
        ) {
            beforeConstructorModifiers.rollbackTo()
            return if (isObject) KotlinSyntaxElementTypes.OBJECT_DECLARATION else KotlinSyntaxElementTypes.CLASS
        }

        // We are still inside a class declaration
        beforeConstructorModifiers.drop()

        val hasConstructorKeyword = atWithRemap(KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD)
        if (hasConstructorKeyword) {
            advance() // CONSTRUCTOR_KEYWORD
        }

        if (at(KotlinSyntaxElementTypes.LPAR)) {
            parseValueParameterList(isFunctionTypeContents = false, typeRequired = true, recoverySet = LBRACE_RBRACE_SET)
            primaryConstructorMarker.done(KotlinSyntaxElementTypes.PRIMARY_CONSTRUCTOR)
        } else if (hasConstructorModifiers || hasConstructorKeyword) {
            // A comprehensive error message for cases like:
            //    class A private : Foo
            // or
            //    class A private {
            primaryConstructorMarker.done(KotlinSyntaxElementTypes.PRIMARY_CONSTRUCTOR)
            if (hasConstructorKeyword) {
                error("Expecting primary constructor parameter list")
            } else {
                error("Expecting 'constructor' keyword")
            }
        } else {
            primaryConstructorMarker.drop()
        }

        if (at(KotlinSyntaxElementTypes.COLON)) {
            advance() // COLON
            parseDelegationSpecifierList()
        }

        val whereMarker = OptionalMarker(isObject)
        parseTypeConstraintsGuarded(typeParametersDeclared)
        whereMarker.error("Where clause is not allowed for objects")

        if (at(KotlinSyntaxElementTypes.LBRACE)) {
            if (enumClass) {
                parseEnumClassBody()
            } else {
                parseClassBody()
            }
        } else if (!optionalBody) {
            val fakeBody = mark()
            error("Expecting a class body")
            fakeBody.done(KotlinSyntaxElementTypes.CLASS_BODY)
        }

        return if (isObject) KotlinSyntaxElementTypes.OBJECT_DECLARATION else KotlinSyntaxElementTypes.CLASS
    }

    private fun parseClass(
        enumClass: Boolean,
        expectKindKeyword: Boolean,
        declarationParsingMode: DeclarationParsingMode,
    ): SyntaxElementType {
        return parseClassOrObject(isObject = false, NameParsingMode.REQUIRED, true, enumClass, expectKindKeyword, declarationParsingMode)
    }

    fun parseObject(nameParsingMode: NameParsingMode, optionalBody: Boolean, declarationParsingMode: DeclarationParsingMode) {
        parseClassOrObject(
            isObject = true, nameParsingMode, optionalBody, enumClass = false, expectKindKeyword = true, declarationParsingMode
        )
    }

    /*
     * enumClassBody
     *   : "{" enumEntries (";" members)? "}"
     *   ;
     */
    private fun parseEnumClassBody() {
        if (!at(KotlinSyntaxElementTypes.LBRACE)) return

        val body = mark()
        builder.enableNewlines()

        advance() // LBRACE

        if (!parseEnumEntries() && !at(KotlinSyntaxElementTypes.RBRACE)) {
            error("Expecting ';' after the last enum entry or '}' to close enum class body")
        }
        parseMembers()
        expect(KotlinSyntaxElementTypes.RBRACE, "Expecting '}' to close enum class body")

        builder.restoreNewlinesState()
        body.done(KotlinSyntaxElementTypes.CLASS_BODY)
    }

    /**
     * enumEntries
     * : enumEntry{","}?
     * ;
     *
     * @return true if enum regular members can follow, false otherwise
     */
    private fun parseEnumEntries(): Boolean {
        while (!eof() && !at(KotlinSyntaxElementTypes.RBRACE)) {
            when (parseEnumEntry()) {
                ParseEnumEntryResult.FAILED ->                     // Special case without any enum entries but with possible members after semicolon
                    if (at(KotlinSyntaxElementTypes.SEMICOLON)) {
                        advance()
                        return true
                    } else {
                        return false
                    }
                ParseEnumEntryResult.NO_DELIMITER -> return false
                ParseEnumEntryResult.COMMA_DELIMITER -> {}
                ParseEnumEntryResult.SEMICOLON_DELIMITER -> return true
            }
        }
        return false
    }

    private enum class ParseEnumEntryResult {
        FAILED,
        NO_DELIMITER,
        COMMA_DELIMITER,
        SEMICOLON_DELIMITER
    }

    /*
     * enumEntry
     *   : modifiers SimpleName ("(" arguments ")")? classBody?
     *   ;
     */
    private fun parseEnumEntry(): ParseEnumEntryResult {
        val entry = mark()

        parseModifierListWithoutContextParameters(NO_MODIFIERS_BEFORE_FOR_ENUM_ENTRY)

        if (!atSetWithRemap(SOFT_KEYWORDS_AT_MEMBER_START) && atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)) {
            advance() // IDENTIFIER

            if (at(KotlinSyntaxElementTypes.LPAR)) {
                // Arguments should be parsed here
                // Also, "fake" constructor call tree is created,
                // with empty type name inside
                val initializerList = mark()
                val delegatorSuperCall = mark()

                val callee = mark()
                val typeReference = mark()
                val type = mark()
                val referenceExpr = mark()
                referenceExpr.done(KotlinSyntaxElementTypes.ENUM_ENTRY_SUPERCLASS_REFERENCE_EXPRESSION)
                type.done(KotlinSyntaxElementTypes.USER_TYPE)
                typeReference.done(KotlinSyntaxElementTypes.TYPE_REFERENCE)
                callee.done(KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE)

                expressionParsing.parseValueArgumentList()
                delegatorSuperCall.done(KotlinSyntaxElementTypes.SUPER_TYPE_CALL_ENTRY)
                initializerList.done(KotlinSyntaxElementTypes.INITIALIZER_LIST)
            }
            if (at(KotlinSyntaxElementTypes.LBRACE)) {
                parseClassBody()
            }
            val commaFound = at(KotlinSyntaxElementTypes.COMMA)
            if (commaFound) {
                advance()
            }
            val semicolonFound = at(KotlinSyntaxElementTypes.SEMICOLON)
            if (semicolonFound) {
                advance()
            }

            // Probably some helper function
            closeDeclarationWithCommentBinders(entry, KotlinSyntaxElementTypes.ENUM_ENTRY, true)
            return if (semicolonFound)
                ParseEnumEntryResult.SEMICOLON_DELIMITER
            else
                (if (commaFound) ParseEnumEntryResult.COMMA_DELIMITER else ParseEnumEntryResult.NO_DELIMITER)
        } else {
            entry.rollbackTo()
            return ParseEnumEntryResult.FAILED
        }
    }

    /*
     * classBody
     *   : ("{" members "}")?
     *   ;
     */
    private fun parseClassBody() {
        val body = mark()

        builder.enableNewlines()

        if (expect(KotlinSyntaxElementTypes.LBRACE, "Expecting a class body")) {
            parseMembers()
            expect(KotlinSyntaxElementTypes.RBRACE, "Missing '}")
        }

        builder.restoreNewlinesState()

        body.done(KotlinSyntaxElementTypes.CLASS_BODY)
    }

    /**
     * members
     * : memberDeclaration*
     * ;
     */
    private fun parseMembers() {
        while (!eof() && !at(KotlinSyntaxElementTypes.RBRACE)) {
            parseMemberDeclaration()
        }
    }

    /*
     * memberDeclaration
     *   : modifiers memberDeclaration'
     *   ;
     *
     * memberDeclaration'
     *   : companionObject
     *   : secondaryConstructor
     *   : function
     *   : property
     *   : class
     *   : extension
     *   : typeAlias
     *   : anonymousInitializer
     *   : object
     *   ;
     */
    private fun parseMemberDeclaration() {
        if (at(KotlinSyntaxElementTypes.SEMICOLON)) {
            advance() // SEMICOLON
            return
        }
        val decl = mark()

        val isCompanionBlock =
            atWithRemap(KotlinSyntaxElementTypes.COMPANION_MODIFIER) && lookahead(1) === KotlinSyntaxElementTypes.LBRACE

        val detector = ModifierDetector(isMemberDeclaration = true)
        parseModifierList(detector, emptySyntaxElementTypeSet())

        val declType = if (isCompanionBlock) {
            parseCompanionBlock()
        } else {
            parseMemberDeclarationRest(detector)
        }

        if (declType == null) {
            errorWithRecovery("Expecting member declaration", emptySyntaxElementTypeSet())
            decl.drop()
        } else {
            closeDeclarationWithCommentBinders(decl, declType, true)
        }
    }

    private fun parseMemberDeclarationRest(modifierDetector: ModifierDetector): SyntaxElementType? {
        var declType = parseCommonDeclaration(
            modifierDetector,
            if (modifierDetector.isCompanionDetected) NameParsingMode.ALLOWED else NameParsingMode.REQUIRED,
            DeclarationParsingMode.MEMBER_OR_TOPLEVEL
        )

        if (declType != null) return declType

        if (atWithRemap(KotlinSyntaxElementTypes.INIT_KEYWORD)) {
            advance() // init
            if (at(KotlinSyntaxElementTypes.LBRACE)) {
                parseBlock()
            } else {
                mark().error("Expecting '{' after 'init'")
            }
            declType = KotlinSyntaxElementTypes.CLASS_INITIALIZER
        } else if (atWithRemap(KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD)) {
            parseSecondaryConstructor()
            declType = KotlinSyntaxElementTypes.SECONDARY_CONSTRUCTOR
        } else if (at(KotlinSyntaxElementTypes.LBRACE)) {
            error("Expecting member declaration")
            parseBlock()
            declType = KotlinSyntaxElementTypes.FUN
        }
        return declType
    }

    private fun parseCompanionBlock(): SyntaxElementType {
        parseClassBody()
        return KotlinSyntaxElementTypes.COMPANION_BLOCK
    }

    /*
     * secondaryConstructor
     *   : modifiers "constructor" valueParameters (":" constructorDelegationCall)? block
     *
     * constructorDelegationCall
     *   : "this" valueArguments
     *   : "super" valueArguments
     */
    private fun parseSecondaryConstructor() {
        require(atWithRemap(KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD))

        advance() // CONSTRUCTOR_KEYWORD

        if (at(KotlinSyntaxElementTypes.LPAR)) {
            parseValueParameterList(isFunctionTypeContents = false, typeRequired = true, recoverySet = VALUE_ARGS_RECOVERY_SET)
        } else {
            errorWithRecovery("Expecting '('", SECONDARY_CONSTRUCTOR_RECOVERY_SET)
        }

        if (at(KotlinSyntaxElementTypes.COLON)) {
            advance() // COLON

            val delegationCall = mark()

            if (at(KotlinSyntaxElementTypes.THIS_KEYWORD) || at(KotlinSyntaxElementTypes.SUPER_KEYWORD)) {
                parseThisOrSuper()
                expressionParsing.parseValueArgumentList()
            } else {
                error("Expecting a 'this' or 'super' constructor call")
                var beforeWrongDelegationCallee: SyntaxTreeBuilder.Marker? = null
                if (!at(KotlinSyntaxElementTypes.LPAR)) {
                    beforeWrongDelegationCallee = mark()
                    advance() // wrong delegation callee
                }
                expressionParsing.parseValueArgumentList()

                if (beforeWrongDelegationCallee != null) {
                    if (at(KotlinSyntaxElementTypes.LBRACE)) {
                        beforeWrongDelegationCallee.drop()
                    } else {
                        beforeWrongDelegationCallee.rollbackTo()
                    }
                }
            }

            delegationCall.done(KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_CALL)
        } else {
            // empty constructor delegation call
            val emptyDelegationCall = mark()
            mark().done(KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_REFERENCE)
            emptyDelegationCall.done(KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_CALL)
        }

        if (at(KotlinSyntaxElementTypes.LBRACE)) {
            parseBlock()
        }
    }

    private fun parseThisOrSuper() {
        require(at(KotlinSyntaxElementTypes.THIS_KEYWORD) || at(KotlinSyntaxElementTypes.SUPER_KEYWORD))
        val mark = mark()

        advance() // THIS_KEYWORD | SUPER_KEYWORD

        mark.done(KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_REFERENCE)
    }

    /*
     * typeAlias
     *   : modifiers "typealias" SimpleName typeParameters? "=" type
     *   ;
     */
    private fun parseTypeAlias(): SyntaxElementType {
        require(at(KotlinSyntaxElementTypes.TYPE_ALIAS_KEYWORD))

        advance() // TYPE_ALIAS_KEYWORD

        expectIdentifierWithRemap("Type name expected", LT_EQ_SEMICOLON_TOP_LEVEL_DECLARATION_FIRST_SET)

        parseTypeParameterList(TYPE_PARAMETER_GT_RECOVERY_SET)

        if (atWithRemap(KotlinSyntaxElementTypes.WHERE_KEYWORD)) {
            val error = mark()
            parseTypeConstraints()
            error.error("Type alias parameters can't have bounds")
        }

        expect(KotlinSyntaxElementTypes.EQ, "Expecting '='", TOP_LEVEL_DECLARATION_FIRST_SEMICOLON_SET)

        parseTypeRef()

        consumeIfSemicolon()

        return KotlinSyntaxElementTypes.TYPEALIAS
    }

    enum class DeclarationParsingMode(
        val accessorsAllowed: Boolean,
        val canBeEnumUsedAsSoftKeyword: Boolean,
    ) {
        MEMBER_OR_TOPLEVEL(accessorsAllowed = true, canBeEnumUsedAsSoftKeyword = true),
        LOCAL(accessorsAllowed = false, canBeEnumUsedAsSoftKeyword = false),
        SCRIPT_TOPLEVEL(accessorsAllowed = true, canBeEnumUsedAsSoftKeyword = false)
    }

    /*
     * variableDeclarationEntry
     *   : SimpleName (":" type)?
     *   ;
     *
     * property
     *   : modifiers ("val" | "var")
     *       typeParameters?
     *       (type ".")?
     *       ("(" variableDeclarationEntry{","} ")" | variableDeclarationEntry)
     *       typeConstraints
     *       ("by" | "=" expression SEMI?)?
     *       (getter? setter? | setter? getter?) SEMI?
     *   ;
     */
    fun parseProperty(mode: DeclarationParsingMode): SyntaxElementType {
        return parseProperty(mode, modifierDetector = null, reparseAllowed = false)
    }

    /**
     * @param modifierDetector the detector of the modifier list before the declaration, or `null` if the context parameter lists
     * of the modifier list are already checked
     * @param reparseAllowed is `false` in the parse of the declaration after [reparsePropertyWithModifierList]
     */
    private fun parseProperty(
        mode: DeclarationParsingMode,
        modifierDetector: ModifierDetector?,
        reparseAllowed: Boolean,
    ): SyntaxElementType {
        val isShortForm = at(KotlinSyntaxElementTypes.VAL_KEYWORD) || at(KotlinSyntaxElementTypes.VAR_KEYWORD)
        if (isShortForm) {
            advance()
        }

        val typeParametersDeclared = at(KotlinSyntaxElementTypes.LT) && parseTypeParameterList(IDENTIFIER_EQ_COLON_SEMICOLON_SET)

        builder.disableJoiningComplexTokens()

        val receiver = mark()
        val receiverTypeDeclared = parseReceiverType("property", PROPERTY_NAME_FOLLOW_SET)

        val multiDeclaration = at(KotlinSyntaxElementTypes.LPAR) || at(KotlinSyntaxElementTypes.LBRACKET)

        errorIf(receiver, multiDeclaration && receiverTypeDeclared, "Receiver type is not allowed on a destructuring declaration")

        // Context parameter lists are syntax errors on destructuring declarations, and only the tokens after the receiver tell
        // a destructuring declaration from a property. Parse the modifier list again if its context parameter lists don't agree.
        if (modifierDetector != null && modifierDetector.contextParameterListsDisagreeWith(multiDeclaration)) {
            if (reparseAllowed) {
                builder.restoreJoiningComplexTokensState()
                return reparsePropertyWithModifierList(mode, modifierDetector, multiDeclaration)
            }
            // The second parse may not reach the same declaration if the first one remapped a token: keep this parse,
            // but don't remember the modifier list
            builder.forgetModifierListWithContextErrors(modifierDetector.modifierListStartOffset)
        }

        val isNameOnTheNextLine = eol()
        val beforeName = mark()

        if (multiDeclaration) {
            parseMultiDeclarationEntry(
                follow = if (isShortForm) PROPERTY_NAME_FOLLOW_SET else DESTRUCTURING_PROPERTY_NAME_FOLLOW_SET,
                recoverySet = PROPERTY_NAME_FOLLOW_MULTI_DECLARATION_RECOVERY_SET,
                mode = if (isShortForm) MultiDeclarationMode.Short else MultiDeclarationMode.Full
            )
        } else {
            parseFunctionOrPropertyName(
                receiverTypeDeclared,
                "property",
                PROPERTY_NAME_FOLLOW_SET,
                PROPERTY_NAME_FOLLOW_FUNCTION_OR_PROPERTY_RECOVERY_SET,  /*nameRequired = */
                true
            )
        }

        builder.restoreJoiningComplexTokensState()

        var noTypeReference = true
        if (at(KotlinSyntaxElementTypes.COLON)) {
            noTypeReference = false
            val type = mark()
            advance() // COLON
            parseTypeRef()
            errorIf(type, multiDeclaration, "Type annotations are not allowed on destructuring declarations")
        }

        parseTypeConstraintsGuarded(typeParametersDeclared)

        if (!parsePropertyDelegateOrAssignment() && isNameOnTheNextLine && noTypeReference && !receiverTypeDeclared) {
            // Do not parse property identifier on the next line if declaration is invalid
            // In most cases this identifier relates to next statement/declaration
            if (!multiDeclaration || isShortForm) {
                beforeName.rollbackTo()
                error("Expecting property name or receiver type")
            } else {
                beforeName.drop()
            }

            return if (multiDeclaration) KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION else KotlinSyntaxElementTypes.PROPERTY
        }

        beforeName.drop()

        // Destructuring declarations have no accessors or backing fields, so the following tokens are left to the caller
        if (mode.accessorsAllowed && !multiDeclaration) {
            // It's only needed for non-local properties, because in local ones:
            // "val a = 1; b" must not be an infix call of b on "val ...;"

            builder.enableNewlines()
            val hasNewLineWithSemicolon = consumeIfSemicolon() && builder.newlineBeforeCurrentToken()
            builder.restoreNewlinesState()

            if (!hasNewLineWithSemicolon) {
                val alreadyRead = PropertyComponentKind.Collector()
                var propertyComponentKind = parsePropertyComponent(alreadyRead)

                while (propertyComponentKind != null) {
                    alreadyRead.collect(propertyComponentKind)
                    propertyComponentKind = parsePropertyComponent(alreadyRead)
                }

                if (!atSetWithRemap(EOL_OR_SEMICOLON_RBRACE_SET)) {
                    if (lastToken !== KotlinSyntaxElementTypes.SEMICOLON) {
                        errorUntil("Property getter or setter expected", PROPERTY_GETTER_OR_SETTER_EXPECTED_RECOVERY_SET)
                    }
                } else {
                    consumeIfSemicolon()
                }
            }
        }

        return if (multiDeclaration) KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION else KotlinSyntaxElementTypes.PROPERTY
    }

    /**
     * Parses the modifier list in [modifierDetector] and the following property or destructuring declaration again,
     * with the context parameter lists of the modifier list as errors if it is a destructuring declaration. Like a modifier list
     * of a class, the modifier list of a destructuring declaration is remembered, so that every parse of an enclosing declaration
     * parses this one only once.
     */
    private fun reparsePropertyWithModifierList(
        mode: DeclarationParsingMode,
        modifierDetector: ModifierDetector,
        destructuringDeclaration: Boolean,
    ): SyntaxElementType {
        val startOffset = modifierDetector.modifierListStartOffset
        if (destructuringDeclaration) {
            builder.rememberModifierListWithContextErrors(startOffset, modifierDetector.contextParameterListOffsets)
        } else {
            builder.forgetModifierListWithContextErrors(startOffset)
        }

        modifierDetector.modifierList!!.precede().rollbackTo()
        val newModifierDetector = ModifierDetector(modifierDetector.isMemberDeclaration)
        parseModifierList(newModifierDetector, modifierDetector.noModifiersBefore, modifierDetector.isLocalDeclaration)
        return parseProperty(mode, newModifierDetector, reparseAllowed = false)
    }

    private fun parsePropertyDelegateOrAssignment(): Boolean {
        return when {
            atWithRemap(KotlinSyntaxElementTypes.BY_KEYWORD) -> {
                parsePropertyDelegate()
                true
            }
            at(KotlinSyntaxElementTypes.EQ) -> {
                advance() // EQ
                expressionParsing.parseExpression()
                true
            }
            else -> false
        }
    }

    /*
     * propertyDelegate
     *   : "by" expression
     *   ;
     */
    private fun parsePropertyDelegate() {
        require(atWithRemap(KotlinSyntaxElementTypes.BY_KEYWORD))
        val delegate = mark()
        advance() // BY_KEYWORD
        expressionParsing.parseExpression()
        delegate.done(KotlinSyntaxElementTypes.PROPERTY_DELEGATE)
    }

    enum class MultiDeclarationMode {
        Short,
        Full,
        FullValOnly,
    }

    /*
     * (SimpleName (":" type){","})
     */
    fun parseMultiDeclarationEntry(follow: SyntaxElementTypeSet, recoverySet: SyntaxElementTypeSet, mode: MultiDeclarationMode) {
        // Parsing multi-name, e.g.
        //   val (a, b) = foo()
        //   (val a: X = aa, var b) = foo()
        //   val [a, b] = foo()
        //   [val a: X, var b] = foo()
        builder.disableNewlines()

        val isParentheses = at(KotlinSyntaxElementTypes.LPAR)
        val closingBrace = if (isParentheses) KotlinSyntaxElementTypes.RPAR else KotlinSyntaxElementTypes.RBRACKET

        advance() // LPAR | LBRACKET

        if (!atSetWithRemap(follow)) {
            while (true) {
                if (at(KotlinSyntaxElementTypes.COMMA)) {
                    errorAndAdvance("Expecting a name")
                } else if (at(closingBrace)) { // For declaration similar to `val () = somethingCall()`
                    error("Expecting a name")
                    break
                }
                val property = mark()

                when (mode) {
                    MultiDeclarationMode.Full -> {
                        if (at(KotlinSyntaxElementTypes.VAL_KEYWORD) || at(KotlinSyntaxElementTypes.VAR_KEYWORD)) {
                            advance()
                        } else {
                            errorWithRecovery("Expecting val or var keyword", recoverySet)
                        }
                    }
                    MultiDeclarationMode.FullValOnly -> {
                        if (at(KotlinSyntaxElementTypes.VAL_KEYWORD)) {
                            advance()
                        } else {
                            errorWithRecovery("Expecting val keyword", recoverySet)
                        }
                    }
                    MultiDeclarationMode.Short -> {
                        parseModifierListWithoutContextParameters(COMMA_RPAR_RBRACKET_COLON_EQ_SET)
                    }
                }

                expectIdentifierWithRemap("Expecting a name", recoverySet)

                if (at(KotlinSyntaxElementTypes.COLON)) {
                    advance() // COLON
                    parseTypeRef(follow)
                }

                if (at(KotlinSyntaxElementTypes.EQ) && closingBrace == KotlinSyntaxElementTypes.RPAR) {
                    advance()
                    expressionParsing.parseSimpleNameExpression()
                }

                property.done(KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION_ENTRY)

                if (!at(KotlinSyntaxElementTypes.COMMA)) break
                advance() // COMMA
                if (at(closingBrace)) break
            }
        }

        expect(closingBrace, if (isParentheses) "Expecting '('" else "Expecting '['", follow)
        builder.restoreNewlinesState()
    }

    private enum class PropertyComponentKind {
        GET,
        SET,
        FIELD;

        class Collector {
            private val collected = booleanArrayOf(false, false, false)

            fun collect(kind: PropertyComponentKind) {
                collected[kind.ordinal] = true
            }

            fun contains(kind: PropertyComponentKind): Boolean {
                return collected[kind.ordinal]
            }
        }
    }

    /*
     * propertyComponent
     *   : modifiers ("get" | "set")
     *   :
     *        (     "get" "(" ")"
     *           |
     *              "set" "(" modifiers parameter ")"
     *           |
     *              "field"
     *        ) functionBody
     *   ;
     */
    private fun parsePropertyComponent(notAllowedKind: PropertyComponentKind.Collector): PropertyComponentKind? {
        val propertyComponent = mark()

        parseModifierListWithoutContextParameters(emptySyntaxElementTypeSet())
        val propertyComponentKind = if (atWithRemap(KotlinSyntaxElementTypes.GET_KEYWORD)) {
            PropertyComponentKind.GET
        } else if (atWithRemap(KotlinSyntaxElementTypes.SET_KEYWORD)) {
            PropertyComponentKind.SET
        } else if (atWithRemap(KotlinSyntaxElementTypes.FIELD_KEYWORD)) {
            PropertyComponentKind.FIELD
        } else {
            propertyComponent.rollbackTo()
            return null
        }

        if (notAllowedKind.contains(propertyComponentKind)) {
            propertyComponent.rollbackTo()
            return null
        }

        advance() // GET_KEYWORD, SET_KEYWORD or FIELD_KEYWORD

        if (!at(KotlinSyntaxElementTypes.LPAR) && propertyComponentKind != PropertyComponentKind.FIELD) {
            // Account for Jet-114 (val a : int get {...})
            if (!atSetWithRemap(ACCESSOR_FIRST_OR_PROPERTY_END)) {
                errorUntil("Accessor body expected", ACCESSOR_BODY_EXPECTED_RECOVERY_SET)
            } else {
                closeDeclarationWithCommentBinders(propertyComponent, KotlinSyntaxElementTypes.PROPERTY_ACCESSOR, true)
                return propertyComponentKind
            }
        }

        builder.disableNewlines()

        if (propertyComponentKind != PropertyComponentKind.FIELD) {
            val parameterList = mark()
            expect(KotlinSyntaxElementTypes.LPAR, "Expecting '('", RPAR_IDENTIFIER_COLON_LBRACE_EQ_SET)
            if (propertyComponentKind == PropertyComponentKind.SET) {
                val setterParameter = mark()
                parseModifierListWithoutContextParameters(COMMA_COLON_RPAR_SET)
                expectIdentifierWithRemap("Expecting parameter name", RPAR_COLON_LBRACE_EQ_SET)

                if (at(KotlinSyntaxElementTypes.COLON)) {
                    advance() // COLON
                    parseTypeRef()
                }
                setterParameter.done(KotlinSyntaxElementTypes.VALUE_PARAMETER)
                if (at(KotlinSyntaxElementTypes.COMMA)) {
                    advance() // COMMA
                }
            }
            if (!at(KotlinSyntaxElementTypes.RPAR)) {
                errorUntil("Expecting ')'", PROPERTY_COMPONENT_RECOVERY_SET)
            }
            if (at(KotlinSyntaxElementTypes.RPAR)) {
                advance()
            }
            parameterList.done(KotlinSyntaxElementTypes.VALUE_PARAMETER_LIST)
        }
        builder.restoreNewlinesState()

        if (at(KotlinSyntaxElementTypes.COLON)) {
            advance()

            parseTypeRef()
        }

        if (propertyComponentKind != PropertyComponentKind.FIELD) {
            parseFunctionContract()
            parseFunctionBody()
        } else if (at(KotlinSyntaxElementTypes.EQ)) {
            advance()
            expressionParsing.parseExpression()
            consumeIfSemicolon()
        }

        if (propertyComponentKind == PropertyComponentKind.FIELD) {
            closeDeclarationWithCommentBinders(propertyComponent, KotlinSyntaxElementTypes.BACKING_FIELD, true)
        } else {
            closeDeclarationWithCommentBinders(propertyComponent, KotlinSyntaxElementTypes.PROPERTY_ACCESSOR, true)
        }

        return propertyComponentKind
    }

    private fun parseFunction(): SyntaxElementType? {
        return parseFunction(false)
    }

    /*
     * function
     *   : modifiers "fun" typeParameters?
     *       (type ".")?
     *       SimpleName
     *       typeParameters? functionParameters (":" type)?
     *       typeConstraints
     *       functionBody?
     *   ;
     */
    @Contract("false -> !null")
    fun parseFunction(failIfIdentifierExists: Boolean): SyntaxElementType? {
        require(at(KotlinSyntaxElementTypes.FUN_MODIFIER))

        advance() // FUN_KEYWORD

        // Recovery for the case of class A { fun| }
        if (at(KotlinSyntaxElementTypes.RBRACE)) {
            error("Function body expected")
            return KotlinSyntaxElementTypes.FUN
        }

        var typeParameterListOccurred = false
        if (at(KotlinSyntaxElementTypes.LT)) {
            parseTypeParameterList(LBRACKET_LBRACE_RBRACE_LPAR_SET)
            typeParameterListOccurred = true
        }

        builder.disableJoiningComplexTokens()

        val receiverFound = parseReceiverType("function", FUNCTION_NAME_FOLLOW_SET)

        if (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) && failIfIdentifierExists) {
            builder.restoreJoiningComplexTokensState()
            return null
        }

        // function as expression has no name
        parseFunctionOrPropertyName(
            receiverFound,
            "function",
            FUNCTION_NAME_FOLLOW_SET,
            FUNCTION_NAME_RECOVERY_SET,
            nameRequired = false
        )

        builder.restoreJoiningComplexTokensState()

        if (at(KotlinSyntaxElementTypes.LT)) {
            var error = mark()
            parseTypeParameterList(LPAR_VALUE_PARAMETERS_FOLLOW_SET)
            if (typeParameterListOccurred) {
                val finishIndex = builder.rawTokenIndex()
                error.rollbackTo()
                error = mark()
                advance(finishIndex - builder.rawTokenIndex())
                error.error("Only one type parameter list is allowed for a function")
            } else {
                error.drop()
            }
            typeParameterListOccurred = true
        }

        if (at(KotlinSyntaxElementTypes.LPAR)) {
            parseValueParameterList(isFunctionTypeContents = false, typeRequired = false, recoverySet = VALUE_PARAMETERS_FOLLOW_SET)
        } else {
            error("Expecting '('")
        }

        if (at(KotlinSyntaxElementTypes.COLON)) {
            advance() // COLON

            parseTypeRef()
        }

        val functionContractOccurred = parseFunctionContract()

        parseTypeConstraintsGuarded(typeParameterListOccurred)

        if (!functionContractOccurred) {
            parseFunctionContract()
        }

        if (at(KotlinSyntaxElementTypes.SEMICOLON)) {
            advance() // SEMICOLON
        } else if (at(KotlinSyntaxElementTypes.EQ) || at(KotlinSyntaxElementTypes.LBRACE)) {
            parseFunctionBody()
        }

        return KotlinSyntaxElementTypes.FUN
    }

    /*
     *   (type "." | annotations)?
     */
    private fun parseReceiverType(title: String?, nameFollow: SyntaxElementTypeSet?): Boolean {
        val annotations = mark()
        val annotationsPresent = parseAnnotations(AnnotationParsingMode.DEFAULT)
        val lastDot = lastDotAfterReceiver()
        val receiverPresent = lastDot != -1
        if (annotationsPresent) {
            if (receiverPresent) {
                annotations.rollbackTo()
            } else {
                annotations.error("Annotations are not allowed in this position")
            }
        } else {
            annotations.drop()
        }

        if (!receiverPresent) return false

        createTruncatedBuilder(lastDot).parseTypeRefWithoutIntersectionsOrUnions()

        if (atSetWithRemap(RECEIVER_TYPE_TERMINATORS)) {
            advance() // expectation
        } else {
            errorWithRecovery("Expecting '.' before a $title name", nameFollow)
        }
        return true
    }

    private fun lastDotAfterReceiver(): Int {
        val pattern = if (at(KotlinSyntaxElementTypes.LPAR)) lastDotAfterReceiverLParPattern else lastDotAfterReceiverNotLParPattern
        pattern.reset()
        return matchTokenStreamPredicate(pattern)
    }

    /*
     * IDENTIFIER
     */
    private fun parseFunctionOrPropertyName(
        receiverFound: Boolean,
        title: String,
        nameFollow: SyntaxElementTypeSet,
        recoverySet: SyntaxElementTypeSet,
        nameRequired: Boolean,
    ) {
        if (!nameRequired && atSetWithRemap(nameFollow)) return  // no name

        if (expectWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)) {
            return
        }

        errorWithRecovery(
            "Expecting " + title + " name" + (if (!receiverFound) " or receiver type" else ""),
            recoverySet
        )
    }

    /*
     * functionBody
     *   : block
     *   : "=" element
     *   ;
     */
    private fun parseFunctionBody() {
        when (tokenId) {
            KotlinSyntaxTokenIds.LBRACE -> {
                parseBlock()
            }
            KotlinSyntaxTokenIds.EQ -> {
                advance() // EQ
                expressionParsing.parseExpression()
                consumeIfSemicolon()
            }
            else -> {
                error("Expecting function body")
            }
        }
    }

    /*
     * block
     *   : "{" (expressions)* "}"
     *   ;
     */
    fun parseBlock() {
        parseBlock(collapse = true)
    }

    private fun parseBlock(collapse: Boolean) {
        val lazyBlock = mark()

        builder.enableNewlines()

        val hasOpeningBrace = expect(KotlinSyntaxElementTypes.LBRACE, "Expecting '{' to open a block")
        val canCollapse = collapse && hasOpeningBrace && isLazy

        if (canCollapse) {
            advanceBalancedBlock()
        } else {
            expressionParsing.parseStatements()
            expect(KotlinSyntaxElementTypes.RBRACE, "Expecting '}'")
        }

        builder.restoreNewlinesState()

        if (canCollapse) {
            lazyBlock.collapse(KotlinSyntaxElementTypes.BLOCK)
        } else {
            lazyBlock.done(KotlinSyntaxElementTypes.BLOCK)
        }
    }

    fun advanceBalancedBlock() {
        var braceCount = 1
        while (!eof()) {
            if (at(KotlinSyntaxElementTypes.LBRACE)) {
                braceCount++
            } else if (at(KotlinSyntaxElementTypes.RBRACE)) {
                braceCount--
            }

            advance()

            if (braceCount == 0) {
                break
            }
        }
    }

    /*
     * delegationSpecifier{","}
     */
    private fun parseDelegationSpecifierList() {
        val list = mark()

        while (true) {
            if (at(KotlinSyntaxElementTypes.COMMA)) {
                errorAndAdvance("Expecting a delegation specifier")
                continue
            }
            parseDelegationSpecifier()
            if (!at(KotlinSyntaxElementTypes.COMMA)) break
            advance() // COMMA
        }

        list.done(KotlinSyntaxElementTypes.SUPER_TYPE_LIST)
    }

    /*
     * delegationSpecifier
     *   : constructorInvocation // type and constructor arguments
     *   : userType
     *   : explicitDelegation
     *   ;
     *
     * explicitDelegation
     *   : userType "by" element
     *   ;
     */
    private fun parseDelegationSpecifier() {
        val delegator = mark()
        val reference = mark()
        parseTypeRef()

        if (atWithRemap(KotlinSyntaxElementTypes.BY_KEYWORD)) {
            reference.drop()
            advance() // BY_KEYWORD
            createForByClause(builder, isLazy).expressionParsing.parseExpression()
            delegator.done(KotlinSyntaxElementTypes.DELEGATED_SUPER_TYPE_ENTRY)
        } else if (at(KotlinSyntaxElementTypes.LPAR)) {
            reference.done(KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE)
            expressionParsing.parseValueArgumentList()
            delegator.done(KotlinSyntaxElementTypes.SUPER_TYPE_CALL_ENTRY)
        } else {
            reference.drop()
            delegator.done(KotlinSyntaxElementTypes.SUPER_TYPE_ENTRY)
        }
    }

    /*
     * typeParameters
     *   : ("<" typeParameter{","} ">"
     *   ;
     */
    private fun parseTypeParameterList(recoverySet: SyntaxElementTypeSet?): Boolean {
        var result = false
        if (at(KotlinSyntaxElementTypes.LT)) {
            val list = mark()

            builder.disableNewlines()
            advance() // LT

            while (true) {
                if (at(KotlinSyntaxElementTypes.COMMA)) errorAndAdvance("Expecting type parameter declaration")
                parseTypeParameter()

                if (!at(KotlinSyntaxElementTypes.COMMA)) break
                advance() // COMMA
                if (at(KotlinSyntaxElementTypes.GT)) {
                    break
                }
            }

            expect(KotlinSyntaxElementTypes.GT, "Missing '>'", recoverySet)
            builder.restoreNewlinesState()
            result = true

            list.done(KotlinSyntaxElementTypes.TYPE_PARAMETER_LIST)
        }
        return result
    }

    /*
     * typeConstraints
     *   : ("where" typeConstraint{","})?
     *   ;
     */
    private fun parseTypeConstraintsGuarded(typeParameterListOccurred: Boolean) {
        val error = mark()
        val constraints = parseTypeConstraints()
        errorIf(error, constraints && !typeParameterListOccurred, "Type constraints are not allowed when no type parameters declared")
    }

    private fun parseTypeConstraints(): Boolean {
        if (atWithRemap(KotlinSyntaxElementTypes.WHERE_KEYWORD)) {
            parseTypeConstraintList()
            return true
        }
        return false
    }

    /*
     * typeConstraint{","}
     */
    private fun parseTypeConstraintList() {
        require(atWithRemap(KotlinSyntaxElementTypes.WHERE_KEYWORD))

        advance() // WHERE_KEYWORD

        val list = mark()

        while (true) {
            if (at(KotlinSyntaxElementTypes.COMMA)) errorAndAdvance("Type constraint expected")
            parseTypeConstraint()
            if (!at(KotlinSyntaxElementTypes.COMMA)) break
            advance() // COMMA
        }

        list.done(KotlinSyntaxElementTypes.TYPE_CONSTRAINT_LIST)
    }

    /*
     * typeConstraint
     *   : annotations SimpleName ":" type
     *   ;
     */
    private fun parseTypeConstraint() {
        val constraint = mark()

        parseAnnotations(AnnotationParsingMode.DEFAULT)

        val reference = mark()
        if (expectIdentifierWithRemap("Expecting type parameter name", COLON_COMMA_LBRACE_RBRACE_TYPE_REF_FIRST_SET)) {
            reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
        } else {
            reference.drop()
        }

        expect(KotlinSyntaxElementTypes.COLON, "Expecting ':' before the upper bound", LBRACE_RBRACE_TYPE_REF_FIRST_SET)

        parseTypeRef()

        constraint.done(KotlinSyntaxElementTypes.TYPE_CONSTRAINT)
    }

    private fun parseFunctionContract(): Boolean {
        if (atWithRemap(CONTRACT_KEYWORD)) {
            expressionParsing.parseContractDescriptionBlock()
            return true
        }
        return false
    }

    /*
     * typeParameter
     *   : modifiers SimpleName (":" userType)?
     *   ;
     */
    private fun parseTypeParameter() {
        if (atSetWithRemap(TYPE_PARAMETER_GT_RECOVERY_SET)) {
            error("Type parameter declaration expected")
            return
        }

        val mark = mark()

        parseModifierListWithoutContextParameters(GT_COMMA_COLON_SET)

        expectIdentifierWithRemap("Type parameter name expected", emptySyntaxElementTypeSet())

        if (at(KotlinSyntaxElementTypes.COLON)) {
            advance() // COLON
            parseTypeRef()
        }

        mark.done(KotlinSyntaxElementTypes.TYPE_PARAMETER)
    }

    fun parseTypeRefWithoutIntersectionsOrUnions() {
        parseTypeRef(emptySyntaxElementTypeSet(), allowSimpleIntersectionTypes = false, allowUnionTypes = false)
    }

    /*
     * type
     *   : typeModifiers typeReference
     *   ;
     *
     * typeReference
     *   : functionType
     *   : userType
     *   : nullableType
     *   : "dynamic"
     *   ;
     *
     * nullableType
     *   : typeReference "?"
     *   ;
     */
    fun parseTypeRef(extraRecoverySet: SyntaxElementTypeSet = emptySyntaxElementTypeSet()) {
        parseTypeRef(extraRecoverySet, allowSimpleIntersectionTypes = true, allowUnionTypes = true)
    }

    private fun parseTypeRef(extraRecoverySet: SyntaxElementTypeSet, allowSimpleIntersectionTypes: Boolean, allowUnionTypes: Boolean) {
        val typeRefMarker = parseTypeRefContents(extraRecoverySet, allowSimpleIntersectionTypes, allowUnionTypes)
        typeRefMarker.done(KotlinSyntaxElementTypes.TYPE_REFERENCE)
    }

    // The extraRecoverySet is needed for the foo(bar<x, 1, y>(z)) case, to tell whether we should stop
    // on expression-indicating symbols or not
    private fun parseTypeRefContents(
        extraRecoverySet: SyntaxElementTypeSet,
        allowSimpleIntersectionTypes: Boolean,
        allowUnionTypes: Boolean,
    ): SyntaxTreeBuilder.Marker {
        var typeRefMarker = mark()

        parseTypeModifierList()

        val lookahead = lookahead(1)
        val lookahead2 = lookahead(2)
        var typeBeforeDot = true
        val withContextParameterList = atWithRemap(KotlinSyntaxElementTypes.CONTEXT_KEYWORD) && lookahead === KotlinSyntaxElementTypes.LPAR
        var wasFunctionTypeParsed = false

        val contextParameterListStart = mark()

        if (withContextParameterList) {
            parseContextParameterList(true)
        }

        var typeElementMarker = mark()

        when {
            atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) &&
                    !(lookahead === KotlinSyntaxElementTypes.DOT && lookahead2 === KotlinSyntaxElementTypes.IDENTIFIER) &&
                    lookahead !== KotlinSyntaxElementTypes.LT
                    && atWithRemap(KotlinSyntaxElementTypes.DYNAMIC_KEYWORD) -> {
                val dynamicType = mark()
                advance() // DYNAMIC_KEYWORD
                dynamicType.done(KotlinSyntaxElementTypes.DYNAMIC_TYPE)
            }
            atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) || at(KotlinSyntaxElementTypes.PACKAGE_KEYWORD) || atParenthesizedMutableForPlatformTypes(0) -> {
                parseUserType()
            }
            at(KotlinSyntaxElementTypes.LPAR) -> {
                val functionOrParenthesizedType = mark()

                // This may be a function parameter list or just a parenthesized type
                advance() // LPAR
                parseTypeRefContents(
                    emptySyntaxElementTypeSet(),  /* allowSimpleIntersectionTypes */
                    allowSimpleIntersectionTypes = true,
                    allowUnionTypes = true,
                ).drop() // parenthesized types, no reference element around it is needed

                if (at(KotlinSyntaxElementTypes.RPAR) && lookahead(1) !== KotlinSyntaxElementTypes.ARROW) {
                    // It's a parenthesized type
                    //    (A)
                    advance()
                    functionOrParenthesizedType.drop()
                } else {
                    // This must be a function type
                    //   (A, B) -> C
                    // or
                    //   (a : A) -> C
                    functionOrParenthesizedType.rollbackTo()
                    parseFunctionType(contextParameterListStart.precede())
                    wasFunctionTypeParsed = true
                }
            }
            else -> {
                errorWithRecovery("Type expected", TYPE_REF_CONTENTS_RECOVERY_SET + extraRecoverySet)
                typeBeforeDot = false
            }
        }

        // Disabling token merge is required for cases like
        //    Int?.(Foo) -> Bar
        builder.disableJoiningComplexTokens()
        typeElementMarker = parseNullableTypeSuffix(typeElementMarker)
        builder.restoreJoiningComplexTokensState()

        var wasIntersection = false
        if (allowSimpleIntersectionTypes && at(KotlinSyntaxElementTypes.AND)) {
            val leftTypeRef = typeElementMarker

            typeElementMarker = typeElementMarker.precede()
            val intersectionType = leftTypeRef.precede()

            leftTypeRef.done(KotlinSyntaxElementTypes.TYPE_REFERENCE)

            advance() // &
            parseTypeRef(extraRecoverySet, allowSimpleIntersectionTypes = true, allowUnionTypes = false)

            intersectionType.done(KotlinSyntaxElementTypes.INTERSECTION_TYPE)
            wasIntersection = true
        }

        var wasUnion = false
        if (allowUnionTypes && at(KotlinSyntaxElementTypes.OR)) {
            val firstTypeRef = typeRefMarker

            typeRefMarker = typeRefMarker.precede()
            val unionType = firstTypeRef.precede()

            firstTypeRef.done(KotlinSyntaxElementTypes.TYPE_REFERENCE)

            while (at(KotlinSyntaxElementTypes.OR)) {
                advance() // |
                parseTypeRef(extraRecoverySet, allowSimpleIntersectionTypes = true, allowUnionTypes = false)
            }

            unionType.done(KotlinSyntaxElementTypes.UNION_TYPE)
            wasUnion = true
        }

        if (typeBeforeDot && at(KotlinSyntaxElementTypes.DOT) && !wasIntersection && !wasUnion && !wasFunctionTypeParsed) {
            // This is a receiver for a function type
            //  A.(B) -> C
            //   ^

            val functionType = contextParameterListStart.precede()

            val receiverTypeRef = typeElementMarker.precede()
            val receiverType = receiverTypeRef.precede()
            receiverTypeRef.done(KotlinSyntaxElementTypes.TYPE_REFERENCE)
            receiverType.done(KotlinSyntaxElementTypes.FUNCTION_TYPE_RECEIVER)

            advance() // DOT

            if (at(KotlinSyntaxElementTypes.LPAR)) {
                parseFunctionType(functionType)
            } else {
                functionType.drop()
                error("Expecting function type")
            }

            wasFunctionTypeParsed = true
        }

        if (withContextParameterList && !wasFunctionTypeParsed) {
            errorWithRecovery("Function type expected", TYPE_REF_CONTENTS_RECOVERY_SET + extraRecoverySet)
        }

        typeElementMarker.drop()
        contextParameterListStart.drop()
        return typeRefMarker
    }

    private fun parseNullableTypeSuffix(typeElementMarker: SyntaxTreeBuilder.Marker): SyntaxTreeBuilder.Marker {
        // ?: is joined regardless of joining state
        var typeElementMarker = typeElementMarker
        while (at(KotlinSyntaxElementTypes.QUEST) && builder.rawLookup(1) !== KotlinSyntaxElementTypes.COLON) {
            val precede = typeElementMarker.precede()
            advance() // QUEST
            typeElementMarker.done(KotlinSyntaxElementTypes.NULLABLE_TYPE)
            typeElementMarker = precede
        }
        return typeElementMarker
    }

    /*
     * userType
     *   : simpleUserType{"."}
     *   ;
     *
     *   recovers on platform types:
     *    - Foo!
     *    - (Mutable)List<Foo>!
     *    - Array<(out) Foo>!
     */
    private fun parseUserType() {
        var userType = mark()

        if (at(KotlinSyntaxElementTypes.PACKAGE_KEYWORD)) {
            val keyword = mark()
            advance() // PACKAGE_KEYWORD
            keyword.error("Expecting an element")
            expect(KotlinSyntaxElementTypes.DOT, "Expecting '.'", USER_TYPE_RECOVERY_SET)
        }

        var reference = mark()
        while (true) {
            recoverOnParenthesizedWordForPlatformTypes(0, "Mutable", true)

            if (expectIdentifierWithRemap("Expecting type name", USER_TYPE_NAME_RECOVERY_SET)) {
                reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
            } else {
                reference.drop()
                break
            }

            parseTypeArgumentList()

            recoverOnPlatformTypeSuffix()

            if (!at(KotlinSyntaxElementTypes.DOT)) {
                break
            }
            if (lookahead(1) === KotlinSyntaxElementTypes.LPAR && !atParenthesizedMutableForPlatformTypes(1)) {
                // This may be a receiver for a function type
                //   Int.(Int) -> Int
                break
            }

            val precede = userType.precede()
            userType.done(KotlinSyntaxElementTypes.USER_TYPE)
            userType = precede

            advance() // DOT
            reference = mark()
        }

        userType.done(KotlinSyntaxElementTypes.USER_TYPE)
    }

    private fun atParenthesizedMutableForPlatformTypes(offset: Int): Boolean {
        return recoverOnParenthesizedWordForPlatformTypes(offset, "Mutable", false)
    }

    private fun recoverOnParenthesizedWordForPlatformTypes(offset: Int, word: String, consume: Boolean): Boolean {
        // Array<(out) Foo>! or (Mutable)List<Bar>!
        if (lookahead(offset) === KotlinSyntaxElementTypes.LPAR &&
            lookahead(offset + 1) === KotlinSyntaxElementTypes.IDENTIFIER &&
            lookahead(offset + 2) === KotlinSyntaxElementTypes.RPAR &&
            lookahead(offset + 3) === KotlinSyntaxElementTypes.IDENTIFIER
        ) {
            val error = mark()

            advance(offset)

            advance() // LPAR
            if (word != builder.tokenText) {
                // something other than "out" / "Mutable"
                error.rollbackTo()
                return false
            } else {
                advance() // IDENTIFIER('out')
                advance() // RPAR

                if (consume) {
                    error.error("Unexpected tokens")
                } else {
                    error.rollbackTo()
                }

                return true
            }
        }
        return false
    }

    private fun recoverOnPlatformTypeSuffix() {
        // Recovery for platform types
        if (at(KotlinSyntaxElementTypes.EXCL)) {
            val error = mark()
            advance() // EXCL
            error.error("Unexpected token")
        }
    }

    /*
     *  (optionalProjection type){","}
     */
    private fun parseTypeArgumentList() {
        if (!at(KotlinSyntaxElementTypes.LT)) return

        val list = mark()

        tryParseTypeArgumentList(emptySyntaxElementTypeSet())

        list.done(KotlinSyntaxElementTypes.TYPE_ARGUMENT_LIST)
    }

    fun tryParseTypeArgumentList(extraRecoverySet: SyntaxElementTypeSet): Boolean {
        builder.disableNewlines()
        advance() // LT

        while (true) {
            val projection = mark()

            recoverOnParenthesizedWordForPlatformTypes(0, "out", true)

            // Currently we do not allow annotations on star projections and probably we should not
            // Annotations on other kinds of type arguments should be parsed as common type annotations (within parseTypeRef call)
            parseTypeArgumentModifierList()

            if (at(KotlinSyntaxElementTypes.MUL)) {
                advance() // MUL
            } else {
                parseTypeRef(extraRecoverySet)
            }
            projection.done(KotlinSyntaxElementTypes.TYPE_PROJECTION)
            if (!at(KotlinSyntaxElementTypes.COMMA)) break
            advance() // COMMA
            if (at(KotlinSyntaxElementTypes.GT)) {
                break
            }
        }

        val atGT = at(KotlinSyntaxElementTypes.GT)
        if (!atGT) {
            error("Expecting a '>'")
        } else {
            advance() // GT
        }
        builder.restoreNewlinesState()
        return atGT
    }

    /*
     * functionType
     *   : (type ".")? "(" parameter{","}? ")" "->" type?
     *   ;
     */
    private fun parseFunctionType(functionType: SyntaxTreeBuilder.Marker) {
        parseFunctionTypeContents(functionType).done(KotlinSyntaxElementTypes.FUNCTION_TYPE)
    }

    private fun parseFunctionTypeContents(functionType: SyntaxTreeBuilder.Marker): SyntaxTreeBuilder.Marker {
        require(at(KotlinSyntaxElementTypes.LPAR)) { tt()!! }

        parseValueParameterList(isFunctionTypeContents = true, typeRequired = true, recoverySet = emptySyntaxElementTypeSet())

        expect(KotlinSyntaxElementTypes.ARROW, "Expecting '->' to specify return type of a function type", TYPE_REF_FIRST)
        parseTypeRef()

        return functionType
    }

    /*
     * functionParameters
     *   : "(" functionParameter{","}? ")"
     *   ;
     *
     * functionParameter
     *   : modifiers functionParameterRest
     *   ;
     *
     * functionParameterRest
     *   : parameter ("=" element)?
     *   ;
     */
    private fun parseValueParameterList(isFunctionTypeContents: Boolean, typeRequired: Boolean, recoverySet: SyntaxElementTypeSet) {
        require(at(KotlinSyntaxElementTypes.LPAR))
        val parameters = mark()

        builder.disableNewlines()

        valueParameterLoop(
            isFunctionTypeContents,
            recoverySet
        ) {
            if (isFunctionTypeContents) {
                if (!tryParseValueParameter(typeRequired)) {
                    val valueParameter = mark()
                    parseFunctionTypeValueParameterModifierList()
                    parseTypeRef()
                    closeDeclarationWithCommentBinders(valueParameter, KotlinSyntaxElementTypes.VALUE_PARAMETER, false)
                }
            } else {
                parseValueParameter(typeRequired)
            }
            return@valueParameterLoop true
        }

        builder.restoreNewlinesState()

        parameters.done(KotlinSyntaxElementTypes.VALUE_PARAMETER_LIST)
    }

    /**
     * @param parseParameter returns `true` if internal parsing is correct
     * @return `true` if the parsing of the entire parameter loop is correct
     */
    private inline fun valueParameterLoop(
        inFunctionTypeContext: Boolean,
        recoverySet: SyntaxElementTypeSet,
        parseParameter: () -> Boolean,
    ): Boolean {
        advance() // LPAR

        var noError = true

        if (!at(KotlinSyntaxElementTypes.RPAR) && !atSetWithRemap(recoverySet)) {
            while (true) {
                val offsetBefore = builder.currentOffset
                if (at(KotlinSyntaxElementTypes.RPAR)) {
                    break
                }

                noError = parseParameter() && noError

                if (at(KotlinSyntaxElementTypes.COMMA)) {
                    advance() // COMMA
                } else if (at(KotlinSyntaxElementTypes.COLON)) {
                    // recovery for the case "fun bar(x: Array<Int> : Int)" when we've just parsed "x: Array<Int>"
                    // error should be reported in the `parseValueParameter` call
                    continue
                } else {
                    if (!at(KotlinSyntaxElementTypes.RPAR)) {
                        error("Expecting comma or ')'")
                        noError = false
                    }
                    if (!atSetWithRemap(if (inFunctionTypeContext) LAMBDA_VALUE_PARAMETER_FIRST else VALUE_PARAMETER_FIRST)) break
                    if (offsetBefore == builder.currentOffset) break
                }
            }
        }

        return expect(KotlinSyntaxElementTypes.RPAR, "Expecting ')'", recoverySet) && noError
    }

    /*
     * functionParameter
     *   : modifiers ("val" | "var")? parameter ("=" element)?
     *   ;
     */
    private fun tryParseValueParameter(typeRequired: Boolean): Boolean {
        return parseValueParameter(rollbackOnFailure = true, typeRequired = typeRequired)
    }

    fun parseValueParameter(typeRequired: Boolean) {
        parseValueParameter(rollbackOnFailure = false, typeRequired = typeRequired)
    }

    private fun parseValueParameter(rollbackOnFailure: Boolean, typeRequired: Boolean): Boolean {
        val parameter = mark()

        parseModifierListWithoutContextParameters(NO_MODIFIER_BEFORE_FOR_VALUE_PARAMETER)

        if (at(KotlinSyntaxElementTypes.VAR_KEYWORD) || at(KotlinSyntaxElementTypes.VAL_KEYWORD)) {
            advance() // VAR_KEYWORD | VAL_KEYWORD
        }

        if (!parseFunctionParameterRest(typeRequired) && rollbackOnFailure) {
            parameter.rollbackTo()
            return false
        }

        closeDeclarationWithCommentBinders(parameter, KotlinSyntaxElementTypes.VALUE_PARAMETER, false)
        return true
    }

    /*
     * functionParameterRest
     *   : parameter ("=" element)?
     *   ;
     */
    private fun parseFunctionParameterRest(typeRequired: Boolean): Boolean {
        var noErrors = true

        if (at(KotlinSyntaxElementTypes.COMMA) || at(KotlinSyntaxElementTypes.RPAR)) {
            error("Expecting a parameter declaration")
            noErrors = false
        } else if (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) && lookahead(1) === KotlinSyntaxElementTypes.LT) {
            // Recovery for the case 'fun foo(Array<String>) {}'
            error("Parameter name expected")
            noErrors = false
            parseTypeRef()
        } else if (at(KotlinSyntaxElementTypes.COLON)) {
            // Recovery for the case 'fun foo(: Int) {}'
            error("Parameter name expected")
            // We keep noErrors == true so that unnamed parameters starting with ":" are not rolled back during parsing of functional types
            advance() // COLON
            parseTypeRef()
        } else {
            expectIdentifierWithRemap("Parameter name expected", PARAMETER_NAME_RECOVERY_SET)

            if (at(KotlinSyntaxElementTypes.COLON)) {
                advance() // COLON

                if (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) && lookahead(1) === KotlinSyntaxElementTypes.COLON) {
                    // recovery for the case "fun foo(x: y: Int)" when we're at "y: " it's likely that this is a name of the next parameter,
                    // not a type reference of the current one
                    error("Type reference expected")
                    return false
                }

                parseTypeRef()
            } else if (typeRequired) {
                errorWithRecovery("Parameters must have type annotation", PARAMETER_NAME_RECOVERY_SET)
                noErrors = false
            }
        }

        if (at(KotlinSyntaxElementTypes.EQ)) {
            advance() // EQ
            expressionParsing.parseExpression()
        }

        return noErrors
    }

    override fun create(builder: SemanticWhitespaceAwareSyntaxBuilder): KotlinParsing {
        return createForTopLevel(builder)
    }

    /**
     * @param isMemberDeclaration is `true` for the modifier list of a declaration in a class body
     */
    class ModifierDetector(val isMemberDeclaration: Boolean = false) {
        var isEnumDetected: Boolean = false
            private set
        var isCompanionDetected: Boolean = false
            private set
        private var parsedContextParameterListOffsets: ContextParameterListOffsets? = null
        private var rememberedContextParameterListOffsets: ContextParameterListOffsets? = null
        private var contextParameterListRejected: Boolean = false
        var modifierListStartOffset: Int = -1
            private set
        var noModifiersBefore: SyntaxElementTypeSet = emptySyntaxElementTypeSet()
            private set
        var isLocalDeclaration: Boolean = false
            private set
        var modifierList: SyntaxTreeBuilder.Marker? = null
            private set

        val hasContextParameterList: Boolean
            get() = parsedContextParameterListOffsets != null

        /**
         * The start and end offsets of the parsed context parameter lists of the modifier list, in pairs.
         */
        val contextParameterListOffsets: IntArray
            get() = parsedContextParameterListOffsets?.toIntArray() ?: IntArray(0)

        /**
         * Records the start of a parse of the modifier list. A parse after a rollback starts with no rejected context parameter list.
         */
        fun modifierListStarted(startOffset: Int, noModifiersBefore: SyntaxElementTypeSet, localDeclaration: Boolean) {
            this.modifierListStartOffset = startOffset
            this.noModifiersBefore = noModifiersBefore
            this.isLocalDeclaration = localDeclaration
            this.contextParameterListRejected = false
            this.modifierList = null
        }

        fun modifierListParsed(modifierList: SyntaxTreeBuilder.Marker) {
            this.modifierList = modifierList
        }

        /**
         * Records that the modifier list has a context parameter list parsed as an error.
         */
        fun contextParameterListRejected() {
            contextParameterListRejected = true
        }

        /**
         * Returns whether the modifier list has context parameter lists that are errors on a declaration that can have context
         * parameters, or context parameters on a declaration that can't, depending on [declarationWithoutContextParameters].
         */
        fun contextParameterListsDisagreeWith(declarationWithoutContextParameters: Boolean): Boolean =
            if (declarationWithoutContextParameters) {
                hasContextParameterList && !contextParameterListRejected
            } else {
                contextParameterListRejected
            }

        fun consume(item: SyntaxElementType?) {
            if (item === KotlinSyntaxElementTypes.ENUM_MODIFIER) {
                this.isEnumDetected = true
            } else if (item === KotlinSyntaxElementTypes.COMPANION_MODIFIER) {
                this.isCompanionDetected = true
            }
        }

        /**
         * Records the start and end offsets of a parsed context parameter list of the modifier list.
         */
        fun contextParameterListParsed(startOffset: Int, endOffset: Int) {
            val offsets = parsedContextParameterListOffsets
                ?: ContextParameterListOffsets(IntArray(0)).also { parsedContextParameterListOffsets = it }
            offsets.add(startOffset, endOffset)
        }

        /**
         * Records the start and end offsets of the context parameter lists of the modifier list, in pairs, that the builder remembered.
         */
        fun contextParameterListsRemembered(offsets: IntArray) {
            rememberedContextParameterListOffsets = ContextParameterListOffsets(offsets)
        }

        /**
         * Returns the parsed or remembered end offset of the context parameter list that starts at [startOffset], or -1 if there is none.
         */
        fun getContextParameterListEndOffset(startOffset: Int): Int {
            val endOffset = parsedContextParameterListOffsets?.findEndOffset(startOffset) ?: -1
            return if (endOffset >= 0) endOffset else rememberedContextParameterListOffsets?.findEndOffset(startOffset) ?: -1
        }
    }

    /**
     * The start and end offsets of context parameter lists, in pairs in source order. A lookup continues after the previous one,
     * so the lookups of a parse of a modifier list, which come in source order, take constant time per list.
     */
    private class ContextParameterListOffsets(private var offsets: IntArray) {
        private var size: Int = offsets.size
        private var cursor: Int = 0

        fun add(startOffset: Int, endOffset: Int) {
            if (size + 2 > offsets.size) {
                offsets = offsets.copyOf(maxOf(4, offsets.size * 2))
            }
            offsets[size++] = startOffset
            offsets[size++] = endOffset
        }

        fun toIntArray(): IntArray = offsets.copyOf(size)

        /**
         * Returns the end offset of the list that starts at [startOffset], or -1 if there is none.
         */
        fun findEndOffset(startOffset: Int): Int {
            // A lookup before the previous one starts a new parse of the modifier list
            if (cursor > 0 && offsets[cursor - 2] >= startOffset) {
                cursor = 0
            }
            while (cursor < size && offsets[cursor] < startOffset) {
                cursor += 2
            }
            if (cursor < size && offsets[cursor] == startOffset) {
                cursor += 2
                return offsets[cursor - 1]
            }
            return -1
        }
    }

    enum class AnnotationParsingMode(
        val isFileAnnotationParsingMode: Boolean,
        val allowAnnotations: Boolean,
        val allowContextList: Boolean,
        val typeContext: Boolean,
        val withSignificantWhitespaceBeforeArguments: Boolean,
    ) {
        DEFAULT(
            isFileAnnotationParsingMode = false,
            allowAnnotations = true,
            allowContextList = true,
            typeContext = false,
            withSignificantWhitespaceBeforeArguments = false
        ),
        FILE_ANNOTATIONS_BEFORE_PACKAGE(
            isFileAnnotationParsingMode = true,
            allowAnnotations = true,
            allowContextList = false,
            typeContext = false,
            withSignificantWhitespaceBeforeArguments = false
        ),
        FILE_ANNOTATIONS_WHEN_PACKAGE_OMITTED(
            isFileAnnotationParsingMode = true,
            allowAnnotations = true,
            allowContextList = false,
            typeContext = false,
            withSignificantWhitespaceBeforeArguments = false
        ),
        TYPE_CONTEXT(
            isFileAnnotationParsingMode = false,
            allowAnnotations = true,
            allowContextList = false,
            typeContext = true,
            withSignificantWhitespaceBeforeArguments = false
        ),
        WITH_SIGNIFICANT_WHITESPACE_BEFORE_ARGUMENTS(
            isFileAnnotationParsingMode = false,
            allowAnnotations = true,
            allowContextList = true,
            typeContext = true,
            withSignificantWhitespaceBeforeArguments = true
        ),
        WITH_SIGNIFICANT_WHITESPACE_BEFORE_ARGUMENTS_NO_CONTEXT(
            isFileAnnotationParsingMode = false,
            allowAnnotations = true,
            allowContextList = false,
            typeContext = true,
            withSignificantWhitespaceBeforeArguments = true
        ),
        NO_ANNOTATIONS_NO_CONTEXT(
            isFileAnnotationParsingMode = false,
            allowAnnotations = false,
            allowContextList = false,
            typeContext = false,
            withSignificantWhitespaceBeforeArguments = false
        )
    }
}
