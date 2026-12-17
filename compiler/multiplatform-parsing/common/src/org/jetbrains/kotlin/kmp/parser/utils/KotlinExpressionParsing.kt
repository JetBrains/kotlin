/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.parser.utils

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.SyntaxElementTypeSet
import com.intellij.platform.syntax.emptySyntaxElementTypeSet
import com.intellij.platform.syntax.parser.SyntaxTreeBuilder
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.AS_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.AS_SAFE
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.BREAK_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.CLASS_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.CONTINUE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.DO_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.ELSE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.FALSE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.FOR_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.FUN_MODIFIER
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.IF_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.INTERFACE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.IN_MODIFIER
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.IS_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.NOT_IN
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.NOT_IS
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.NULL_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.OBJECT_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.PACKAGE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.RETURN_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.SUPER_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.THIS_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.THROW_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.TRUE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.TRY_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.TYPE_ALIAS_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.VAL_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.VAR_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.WHEN_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.WHILE_KEYWORD
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.parser.BinaryOperationPrecedence
import org.jetbrains.kotlin.kmp.parser.utils.KotlinParsing.Companion.EXPRESSION_FIRST
import org.jetbrains.kotlin.kmp.parser.utils.KotlinParsing.Companion.EXPRESSION_FOLLOW
import org.jetbrains.kotlin.kmp.parser.utils.KotlinParsing.MultiDeclarationMode
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds

internal open class KotlinExpressionParsing(
    builder: SemanticWhitespaceAwareSyntaxBuilder,
    private val kotlinParsing: KotlinParsing,
    isLazy: Boolean = true,
) : AbstractKotlinParsing(builder, isLazy) {
    companion object {
        private val WHEN_CONDITION_RECOVERY_SET = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.RBRACE,
            IN_MODIFIER,
            NOT_IN,
            IS_KEYWORD,
            NOT_IS,
            ELSE_KEYWORD
        )
        private val WHEN_CONDITION_RECOVERY_SET_WITH_ARROW = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.RBRACE,
            IN_MODIFIER,
            NOT_IN,
            IS_KEYWORD,
            NOT_IS,
            ELSE_KEYWORD,
            KotlinSyntaxElementTypes.ARROW,
            KotlinSyntaxElementTypes.DOT
        )

        private val TOKEN_SET_TO_FOLLOW_AFTER_DESTRUCTURING_DECLARATION_IN_LAMBDA =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.ARROW, KotlinSyntaxElementTypes.COMMA, KotlinSyntaxElementTypes.COLON)
        private val TOKEN_SET_TO_FOLLOW_AFTER_DESTRUCTURING_DECLARATION_IN_LAMBDA_RECOVERY =
            TOKEN_SET_TO_FOLLOW_AFTER_DESTRUCTURING_DECLARATION_IN_LAMBDA + KotlinParsing.PARAMETER_NAME_RECOVERY_SET
        private val EQ_RPAR_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.RPAR)
        private val ARROW_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.ARROW)
        private val ARROW_COMMA_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.ARROW, KotlinSyntaxElementTypes.COMMA)
        private val IN_KEYWORD_R_PAR_COLON_SET = syntaxElementTypeSetOf(IN_MODIFIER, KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.COLON)
        private val IN_KEYWORD_L_BRACE_SET = syntaxElementTypeSetOf(IN_MODIFIER, KotlinSyntaxElementTypes.LBRACE)
        private val IN_KEYWORD_L_BRACE_RECOVERY_SET = IN_KEYWORD_L_BRACE_SET + KotlinParsing.PARAMETER_NAME_RECOVERY_SET
        private val COLON_IN_KEYWORD_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.COLON, IN_MODIFIER)
        private val L_PAR_L_BRACE_R_PAR_SET = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RPAR)
        private val IN_KEYWORD_SET = syntaxElementTypeSetOf(IN_MODIFIER)
        private val TRY_CATCH_RECOVERY_TOKEN_SET =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.FINALLY_KEYWORD, KotlinSyntaxElementTypes.CATCH_KEYWORD)

        private val TYPE_ARGUMENT_LIST_STOPPERS = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.INTEGER_LITERAL,
            KotlinSyntaxElementTypes.FLOAT_LITERAL,
            KotlinSyntaxElementTypes.CHARACTER_LITERAL,
            KotlinSyntaxElementTypes.INTERPOLATION_PREFIX,
            KotlinSyntaxElementTypes.OPEN_QUOTE,
            PACKAGE_KEYWORD,
            AS_KEYWORD,
            TYPE_ALIAS_KEYWORD,
            INTERFACE_KEYWORD,
            CLASS_KEYWORD,
            THIS_KEYWORD,
            VAL_KEYWORD,
            VAR_KEYWORD,
            FUN_MODIFIER,
            FOR_KEYWORD,
            NULL_KEYWORD,
            TRUE_KEYWORD,
            FALSE_KEYWORD,
            IS_KEYWORD,
            THROW_KEYWORD,
            RETURN_KEYWORD,
            BREAK_KEYWORD,
            CONTINUE_KEYWORD,
            OBJECT_KEYWORD,
            IF_KEYWORD,
            TRY_KEYWORD,
            ELSE_KEYWORD,
            WHILE_KEYWORD,
            DO_KEYWORD,
            WHEN_KEYWORD,
            KotlinSyntaxElementTypes.RBRACKET,
            KotlinSyntaxElementTypes.RBRACE,
            KotlinSyntaxElementTypes.RPAR,
            KotlinSyntaxElementTypes.PLUSPLUS,
            KotlinSyntaxElementTypes.MINUSMINUS,
            KotlinSyntaxElementTypes.EXCLEXCL,  // MUL,
            KotlinSyntaxElementTypes.PLUS,
            KotlinSyntaxElementTypes.MINUS,
            KotlinSyntaxElementTypes.EXCL,
            KotlinSyntaxElementTypes.DIV,
            KotlinSyntaxElementTypes.PERC,
            KotlinSyntaxElementTypes.LTEQ,  // TODO GTEQ,   foo<bar, baz>=x
            KotlinSyntaxElementTypes.EQEQEQ,
            KotlinSyntaxElementTypes.EXCLEQEQEQ,
            KotlinSyntaxElementTypes.EQEQ,
            KotlinSyntaxElementTypes.EXCLEQ,
            KotlinSyntaxElementTypes.ANDAND,
            KotlinSyntaxElementTypes.OROR,
            KotlinSyntaxElementTypes.SAFE_ACCESS,
            KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS,
            KotlinSyntaxElementTypes.ELVIS,
            KotlinSyntaxElementTypes.SEMICOLON,
            KotlinSyntaxElementTypes.RANGE,
            KotlinSyntaxElementTypes.RANGE_UNTIL,
            KotlinSyntaxElementTypes.EQ,
            KotlinSyntaxElementTypes.MULTEQ,
            KotlinSyntaxElementTypes.DIVEQ,
            KotlinSyntaxElementTypes.PERCEQ,
            KotlinSyntaxElementTypes.PLUSEQ,
            KotlinSyntaxElementTypes.MINUSEQ,
            NOT_IN,
            NOT_IS,
            KotlinSyntaxElementTypes.COLONCOLON,
            KotlinSyntaxElementTypes.COLON
        )

        val STATEMENT_FIRST: SyntaxElementTypeSet = EXPRESSION_FIRST +
                syntaxElementTypeSetOf( // declaration
                    FUN_MODIFIER,
                    VAL_KEYWORD,
                    VAR_KEYWORD,
                    INTERFACE_KEYWORD,
                    CLASS_KEYWORD,
                    TYPE_ALIAS_KEYWORD
                ) +
                KotlinSyntaxElementTypes.MODIFIERS

        private val STATEMENT_NEW_LINE_QUICK_RECOVERY_SET: SyntaxElementTypeSet =
            STATEMENT_FIRST.intersect(KotlinSyntaxElementTypes.HARD_KEYWORDS_AND_MODIFIERS - IN_MODIFIER) + KotlinSyntaxElementTypes.EOL_OR_SEMICOLON

        private val ALLOW_NEWLINE_OPERATIONS = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.DOT, KotlinSyntaxElementTypes.SAFE_ACCESS, KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS,
            KotlinSyntaxElementTypes.COLON,
            AS_KEYWORD,
            AS_SAFE,
            KotlinSyntaxElementTypes.ELVIS,  // Can't allow `is` and `!is` because of when entry conditions: IS_KEYWORD, NOT_IS,
            KotlinSyntaxElementTypes.ANDAND,
            KotlinSyntaxElementTypes.OROR
        )

        private fun doneOrDrop(
            marker: SyntaxTreeBuilder.Marker,
            type: SyntaxElementType,
            condition: Boolean,
        ) {
            if (condition) {
                marker.done(type)
            } else {
                marker.drop()
            }
        }

        // typeArguments? valueArguments : typeArguments : arrayAccess
        val POSTFIX_OPERATIONS =
            syntaxElementTypeSetOf(
                KotlinSyntaxElementTypes.PLUSPLUS,
                KotlinSyntaxElementTypes.MINUSMINUS,
                KotlinSyntaxElementTypes.EXCLEXCL,
                KotlinSyntaxElementTypes.DOT,
                KotlinSyntaxElementTypes.SAFE_ACCESS,
                KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS
            )
        val PREFIX_OPERATIONS = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.MINUS, KotlinSyntaxElementTypes.PLUS, KotlinSyntaxElementTypes.MINUSMINUS, KotlinSyntaxElementTypes.PLUSPLUS, KotlinSyntaxElementTypes.EXCL)

        val MIN_BINARY_OPERATION_PRECEDENCE: BinaryOperationPrecedence = BinaryOperationPrecedence.entries.first()

        val MAX_BINARY_OPERATION_PRECEDENCE: BinaryOperationPrecedence = BinaryOperationPrecedence.entries.last()
    }

    /*
     * element
     *   : annotations element
     *   : "(" element ")" // see tupleLiteral
     *   : literalConstant
     *   : functionLiteral
     *   : tupleLiteral
     *   : "null"
     *   : "this" ("<" type ">")?
     *   : expressionWithPrecedences
     *   : if
     *   : try
     *   : "typeof" "(" element ")"
     *   : "new" constructorInvocation
     *   : objectLiteral
     *   : declaration
     *   : jump
     *   : loop
     *   // block is syntactically equivalent to a functionLiteral with no parameters
     *   ;
     */
    fun parseExpression(messageIfNotExpressionFirst: String = "Expecting an expression") {
        if (!atSetWithRemap(EXPRESSION_FIRST)) {
            error(messageIfNotExpressionFirst)
            return
        }

        parseBinaryExpression(BinaryOperationPrecedence.ASSIGNMENT)
    }

    /**
     * ```
     * element (operation element)*
     * ```
     *
     * @return minPrecedence that should be considered during further parsing.
     * It's actual for `IS` operation because it's handled in a special way since it doesn't use recursive parsing on RHS
     */
    private fun parseBinaryExpression(maxPrecedence: BinaryOperationPrecedence?): BinaryOperationPrecedence {
        requireNotNull(maxPrecedence) { "Shouldn't be here" }

        var expression = mark()

        parsePrefixExpression()

        var minPrecedence = MIN_BINARY_OPERATION_PRECEDENCE

        while (!interruptedWithNewLine()) {
            val operation = tt()

            /*
                Match all allowed operations with the current or higher priority (lower precedence) at once.
                For instance, if the precedence is COMPARISON, we can match ADDITIVE, MULTIPLICATIVE but cannot match CONJUNCTION.
                The lowest priority is ASSIGNMENT.

                If the map doesn't contain the given token, the further parsing is not performed. Later that token either will be handled
                by an outer 'parseBinaryExpression()' call with a lower binary priority (higher precedence) or will not be handled at all
                if the expression is not binary.

                All Kotlin binary operations are syntactically left-associative.
                That's why we always use higher priority on recursive `parseBinaryExpression` call.

                If a right-associative operation is added, the same priority instead of the highest should be passed to the recursive call.
            */
            val nextPrecedence = BinaryOperationPrecedence.TOKEN_TO_BINARY_PRECEDENCE_MAP_WITH_SOFT_IDENTIFIERS[operation]
            if (nextPrecedence == null || nextPrecedence.ordinal > maxPrecedence.ordinal || nextPrecedence.ordinal < minPrecedence.ordinal) {
                break
            }

            if (nextPrecedence == BinaryOperationPrecedence.INFIX && KotlinSyntaxElementTypes.SOFT_KEYWORDS_AND_MODIFIERS.contains(operation)) {
                // Remap soft keywords and modifiers that are treated as infix functions since there is no mutating `atSetWithRemap` call
                builder.remapCurrentToken(KotlinSyntaxElementTypes.IDENTIFIER)
            }

            parseOperationReference()

            val resultType: SyntaxElementType = when (operation.syntaxId) {
                KotlinSyntaxTokenIds.AS_KEYWORD, KotlinSyntaxTokenIds.AS_SAFE -> {
                    kotlinParsing.parseTypeRefWithoutIntersectionsOrUnions()
                    minPrecedence = BinaryOperationPrecedence.AS
                    KotlinSyntaxElementTypes.BINARY_WITH_TYPE
                }
                KotlinSyntaxTokenIds.IS_KEYWORD, KotlinSyntaxTokenIds.NOT_IS -> {
                    kotlinParsing.parseTypeRefWithoutIntersectionsOrUnions()
                    // The handling of `is`, it doesn't parse RHS recursively and greedily.
                    // To prevent parsing of more prioritized operations next to `is` (for instance, INFIX, RANGE, and others),
                    // use the `minPrecedence` in addition to `maxPrecedence`.
                    minPrecedence = BinaryOperationPrecedence.IN_OR_IS
                    KotlinSyntaxElementTypes.IS_EXPRESSION
                }
                else -> {
                    // Parse operations with higher priorities greedily.
                    minPrecedence = parseBinaryExpression(nextPrecedence.higherPriority)
                    KotlinSyntaxElementTypes.BINARY_EXPRESSION
                }
            }

            expression.done(resultType)
            expression = expression.precede()
        }

        expression.drop()

        return minPrecedence
    }

    /*
     * label prefixExpression
     */
    private fun parseLabeledExpression() {
        val expression = mark()
        parseLabelDefinition()
        parsePrefixExpression()
        expression.done(KotlinSyntaxElementTypes.LABELED_EXPRESSION)
    }

    /*
     * operation? prefixExpression
     */
    private fun parsePrefixExpression() {
        if (at(KotlinSyntaxElementTypes.AT)) {
            if (!parseLocalDeclaration(rollbackIfDefinitelyNotExpression = false, isScriptTopLevel = false)) {
                val expression = mark()
                kotlinParsing.parseAnnotations(KotlinParsing.AnnotationParsingMode.DEFAULT)
                parsePrefixExpression()
                expression.done(KotlinSyntaxElementTypes.ANNOTATED_EXPRESSION)
            }
        } else {
            builder.disableJoiningComplexTokens()
            if (this.isAtLabelDefinitionOrMissingIdentifier) {
                builder.restoreJoiningComplexTokensState()
                parseLabeledExpression()
            } else if (atSetWithRemap(PREFIX_OPERATIONS)) {
                val expression = mark()

                parseOperationReference()

                builder.restoreJoiningComplexTokensState()

                parsePrefixExpression()
                expression.done(KotlinSyntaxElementTypes.PREFIX_EXPRESSION)
            } else {
                builder.restoreJoiningComplexTokensState()
                parsePostfixExpression()
            }
        }
    }

    /*
     * doubleColonSuffix
     *   : "::" SimpleName typeArguments?
     *   ;
     */
    private fun parseDoubleColonSuffix(expression: SyntaxTreeBuilder.Marker): Boolean {
        if (!at(KotlinSyntaxElementTypes.COLONCOLON)) return false

        advance() // COLONCOLON

        if (at(CLASS_KEYWORD)) {
            advance() // CLASS_KEYWORD

            expression.done(KotlinSyntaxElementTypes.CLASS_LITERAL_EXPRESSION)
            return true
        }

        parseSimpleNameExpression()

        if (at(KotlinSyntaxElementTypes.LT)) {
            val typeArgumentList = mark()
            if (kotlinParsing.tryParseTypeArgumentList(TYPE_ARGUMENT_LIST_STOPPERS)) {
                typeArgumentList.error("Type arguments are not allowed")
            } else {
                typeArgumentList.rollbackTo()
            }
        }

        if (at(KotlinSyntaxElementTypes.LPAR) && !builder.newlineBeforeCurrentToken()) {
            val lpar = mark()
            parseCallSuffix()
            lpar.error("This syntax is reserved for future use; to call a reference, enclose it in parentheses: (foo::bar)(args)")
        }

        expression.done(KotlinSyntaxElementTypes.CALLABLE_REFERENCE_EXPRESSION)
        return true
    }

    private fun skipQuestionMarksBeforeDoubleColon() {
        if (at(KotlinSyntaxElementTypes.QUEST)) {
            var k = 1
            while (lookahead(k) === KotlinSyntaxElementTypes.QUEST) k++
            if (lookahead(k) === KotlinSyntaxElementTypes.COLONCOLON) {
                while (k > 0) {
                    advance() // QUEST
                    k--
                }
            }
        }
    }

    /*
     * postfixUnaryExpression
     *   : atomicExpression postfixUnaryOperation*
     *   ;
     *
     * postfixUnaryOperation
     *   : "++" : "--" : "!!"
     *   : typeArguments? valueArguments (getEntryPoint? functionLiteral)
     *   : typeArguments (getEntryPoint? functionLiteral)
     *   : arrayAccess
     *   : memberAccessOperation postfixUnaryExpression // TODO: Review
     *   ;
     */
    private fun parsePostfixExpression() {
        var expression = mark()

        var firstExpressionParsed = if (at(KotlinSyntaxElementTypes.COLONCOLON)) parseDoubleColonSuffix(mark()) else parseAtomicExpression()

        while (true) {
            if (interruptedWithNewLine()) {
                break
            } else if (at(KotlinSyntaxElementTypes.LBRACKET)) {
                parseArrayAccess()
                expression.done(KotlinSyntaxElementTypes.ARRAY_ACCESS_EXPRESSION)
            } else if (parseCallSuffix()) {
                expression.done(KotlinSyntaxElementTypes.CALL_EXPRESSION)
            } else if (at(KotlinSyntaxElementTypes.DOT) || at(KotlinSyntaxElementTypes.SAFE_ACCESS) || at(KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS)) {
                val expressionType = when {
                    at(KotlinSyntaxElementTypes.DOT) -> KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION
                    at(KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS) -> KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS_EXPRESSION
                    else -> KotlinSyntaxElementTypes.SAFE_ACCESS_EXPRESSION
                }
                advance() // DOT or SAFE_ACCESS

                if (!firstExpressionParsed) {
                    expression.drop()
                    expression = mark()
                    firstExpressionParsed = parseAtomicExpression()
                    continue
                }

                parseSelectorCallExpression()

                expression.done(expressionType)
            } else if (atSetWithRemap(POSTFIX_OPERATIONS)) {
                parseOperationReference()
                expression.done(KotlinSyntaxElementTypes.POSTFIX_EXPRESSION)
            } else {
                skipQuestionMarksBeforeDoubleColon()
                if (!parseDoubleColonSuffix(expression)) {
                    break
                }
            }
            expression = expression.precede()
        }
        expression.drop()
    }

    /*
     * callSuffix
     *   : typeArguments? valueArguments annotatedLambda
     *   : typeArguments annotatedLambda
     *   ;
     */
    private fun parseCallSuffix(): Boolean {
        if (!parseCallWithClosure()) { // do nothing if parsing of call with closure is successful
            when (tokenId) {
                KotlinSyntaxTokenIds.LPAR -> {
                    parseValueArgumentList()
                    parseCallWithClosure()
                }
                KotlinSyntaxTokenIds.LT -> {
                    val typeArgumentList = mark()
                    if (kotlinParsing.tryParseTypeArgumentList(TYPE_ARGUMENT_LIST_STOPPERS)) {
                        typeArgumentList.done(KotlinSyntaxElementTypes.TYPE_ARGUMENT_LIST)
                        if (!builder.newlineBeforeCurrentToken() && at(KotlinSyntaxElementTypes.LPAR)) parseValueArgumentList()
                        parseCallWithClosure()
                    } else {
                        typeArgumentList.rollbackTo()
                        return false
                    }
                }
                else -> {
                    return false
                }
            }
        }

        return true
    }

    /*
     * atomicExpression typeParameters? valueParameters? functionLiteral*
     */
    private fun parseSelectorCallExpression() {
        val mark = mark()
        parseAtomicExpression()
        if (!builder.newlineBeforeCurrentToken() && parseCallSuffix()) {
            mark.done(KotlinSyntaxElementTypes.CALL_EXPRESSION)
        } else {
            mark.drop()
        }
    }

    private fun parseOperationReference() {
        val operationReference = mark()
        advance() // operation
        operationReference.done(KotlinSyntaxElementTypes.OPERATION_REFERENCE)
    }

    /*
     * annotatedLambda*
     */
    protected open fun parseCallWithClosure(): Boolean {
        var success = false

        while (true) {
            val argument = mark()

            if (!parseAnnotatedLambda(preferBlock = false)) {
                argument.drop()
                break
            }

            argument.done(KotlinSyntaxElementTypes.LAMBDA_ARGUMENT)
            success = true
        }

        return success
    }

    /*
     * annotatedLambda
     *  : ("@" annotationEntry)* labelDefinition? functionLiteral
     */
    private fun parseAnnotatedLambda(preferBlock: Boolean): Boolean {
        val annotated = mark()

        val wereAnnotations = kotlinParsing.parseAnnotations(KotlinParsing.AnnotationParsingMode.DEFAULT)
        val labeled = mark()

        val wasLabel = this.isAtLabelDefinitionOrMissingIdentifier
        if (wasLabel) {
            parseLabelDefinition()
        }

        if (!at(KotlinSyntaxElementTypes.LBRACE)) {
            annotated.rollbackTo()
            return false
        }

        parseFunctionLiteral(preferBlock, collapse = true)

        doneOrDrop(labeled, KotlinSyntaxElementTypes.LABELED_EXPRESSION, wasLabel)
        doneOrDrop(annotated, KotlinSyntaxElementTypes.ANNOTATED_EXPRESSION, wereAnnotations)

        return true
    }

    val isAtLabelDefinitionOrMissingIdentifier: Boolean
        get() = (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) && builder.rawLookup(1) === KotlinSyntaxElementTypes.AT) || at(KotlinSyntaxElementTypes.AT)

    /*
    * atomicExpression
    *   : "this" label?
    *   : "super" ("<" type ">")? label?
    *   : objectLiteral
    *   : jump
    *   : if
    *   : when
    *   : try
    *   : loop
    *   : literalConstant
    *   : functionLiteral
    *   : declaration
    *   : SimpleName
    *   : collectionLiteral
    *   ;
    */
    private fun parseAtomicExpression(): Boolean {
        var ok = true

        when (tokenId) {
            KotlinSyntaxTokenIds.LPAR -> parseParenthesizedExpression()
            KotlinSyntaxTokenIds.LBRACKET -> parseCollectionLiteralExpression()
            KotlinSyntaxTokenIds.THIS_KEYWORD -> parseThisExpression()
            KotlinSyntaxTokenIds.SUPER_KEYWORD -> parseSuperExpression()
            KotlinSyntaxTokenIds.OBJECT_KEYWORD -> parseObjectLiteral()
            KotlinSyntaxTokenIds.THROW_KEYWORD -> parseThrow()
            KotlinSyntaxTokenIds.RETURN_KEYWORD -> parseReturn()
            KotlinSyntaxTokenIds.CONTINUE_KEYWORD -> parseJump(KotlinSyntaxElementTypes.CONTINUE)
            KotlinSyntaxTokenIds.BREAK_KEYWORD -> parseJump(KotlinSyntaxElementTypes.BREAK)
            KotlinSyntaxTokenIds.IF_KEYWORD -> parseIf()
            KotlinSyntaxTokenIds.WHEN_KEYWORD -> parseWhen()
            KotlinSyntaxTokenIds.TRY_KEYWORD -> parseTry()
            KotlinSyntaxTokenIds.FOR_KEYWORD -> parseFor()
            KotlinSyntaxTokenIds.WHILE_KEYWORD -> parseWhile()
            KotlinSyntaxTokenIds.DO_KEYWORD -> parseDoWhile()
            KotlinSyntaxTokenIds.IDENTIFIER -> {
                // Try to parse an anonymous function with context parameters
                if (atWithRemap(KotlinSyntaxElementTypes.CONTEXT_KEYWORD) && lookahead(1) === KotlinSyntaxElementTypes.LPAR) {
                    if (parseLocalDeclaration(rollbackIfDefinitelyNotExpression = true, isScriptTopLevel = false)) {
                        return true
                    } else {
                        atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER)
                    }
                }

                parseSimpleNameExpression()
            }
            KotlinSyntaxTokenIds.LBRACE -> parseFunctionLiteral()
            KotlinSyntaxTokenIds.INTERPOLATION_PREFIX,
            KotlinSyntaxTokenIds.OPEN_QUOTE,
                -> parseStringTemplate()
            KotlinSyntaxTokenIds.TRUE_KEYWORD,
            KotlinSyntaxTokenIds.FALSE_KEYWORD,
                -> parseOneTokenExpression(KotlinSyntaxElementTypes.BOOLEAN_CONSTANT)
            KotlinSyntaxTokenIds.INTEGER_LITERAL -> parseOneTokenExpression(KotlinSyntaxElementTypes.INTEGER_CONSTANT)
            KotlinSyntaxTokenIds.CHARACTER_LITERAL -> parseOneTokenExpression(KotlinSyntaxElementTypes.CHARACTER_CONSTANT)
            KotlinSyntaxTokenIds.FLOAT_LITERAL -> parseOneTokenExpression(KotlinSyntaxElementTypes.FLOAT_CONSTANT)
            KotlinSyntaxTokenIds.NULL_KEYWORD -> parseOneTokenExpression(KotlinSyntaxElementTypes.NULL)
            KotlinSyntaxTokenIds.CLASS_KEYWORD,
            KotlinSyntaxTokenIds.INTERFACE_KEYWORD,
            KotlinSyntaxTokenIds.FUN_MODIFIER,
            KotlinSyntaxTokenIds.VAL_KEYWORD,
            KotlinSyntaxTokenIds.VAR_KEYWORD,
            KotlinSyntaxTokenIds.TYPE_ALIAS_KEYWORD,
                -> {
                if (!parseLocalDeclaration(
                        rollbackIfDefinitelyNotExpression = builder.newlineBeforeCurrentToken(),
                        isScriptTopLevel = false
                    )
                ) {
                    ok = false
                }
            }
            else -> ok = false
        }

        if (!ok) {
            // TODO: better recovery if FIRST(element) did not match
            errorWithRecovery("Expecting an element", EXPRESSION_FOLLOW + syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LONG_TEMPLATE_ENTRY_END))
        }

        return ok
    }

    /*
     * stringTemplate
     *   : INTERPOLATION_PREFIX OPEN_QUOTE stringTemplateElement* CLOSING_QUOTE
     *   ;
     */
    private fun parseStringTemplate() {
        require(at(KotlinSyntaxElementTypes.INTERPOLATION_PREFIX) || at(KotlinSyntaxElementTypes.OPEN_QUOTE))

        val template = mark()

        if (at(KotlinSyntaxElementTypes.INTERPOLATION_PREFIX)) {
            val mark = mark()
            advance() // INTERPOLATION_PREFIX
            mark.done(KotlinSyntaxElementTypes.STRING_INTERPOLATION_PREFIX);
        }

        require(at(KotlinSyntaxElementTypes.OPEN_QUOTE))
        advance() // OPEN_QUOTE

        while (!eof()) {
            if (at(KotlinSyntaxElementTypes.CLOSING_QUOTE) || at(KotlinSyntaxElementTypes.DANGLING_NEWLINE)) {
                break
            }
            parseStringTemplateElement()
        }

        if (at(KotlinSyntaxElementTypes.DANGLING_NEWLINE)) {
            errorAndAdvance("Expecting '\"'")
        } else {
            expect(KotlinSyntaxElementTypes.CLOSING_QUOTE, "Expecting '\"'")
        }
        template.done(KotlinSyntaxElementTypes.STRING_TEMPLATE)
    }

    /*
     * stringTemplateElement
     *   : RegularStringPart
     *   : ShortTemplateEntrySTART (SimpleName | "this")
     *   : EscapeSequence
     *   : longTemplate
     *   ;
     *
     * longTemplate
     *   : "${" expression "}"
     *   ;
     */
    private fun parseStringTemplateElement() {
        when (tokenId) {
            KotlinSyntaxTokenIds.REGULAR_STRING_PART -> {
                val mark = mark()
                advance() // REGULAR_STRING_PART
                mark.done(KotlinSyntaxElementTypes.LITERAL_STRING_TEMPLATE_ENTRY)
            }
            KotlinSyntaxTokenIds.ESCAPE_SEQUENCE -> {
                val mark = mark()
                advance() // ESCAPE_SEQUENCE
                mark.done(KotlinSyntaxElementTypes.ESCAPE_STRING_TEMPLATE_ENTRY)
            }
            KotlinSyntaxTokenIds.SHORT_TEMPLATE_ENTRY_START -> {
                val entry = mark()
                advance() // SHORT_TEMPLATE_ENTRY_START

                if (at(THIS_KEYWORD)) {
                    val thisExpression = mark()
                    val reference = mark()
                    advance() // THIS_KEYWORD
                    reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
                    thisExpression.done(KotlinSyntaxElementTypes.THIS_EXPRESSION)
                } else {
                    val keyword = KotlinSyntaxElementTypes.getHardKeywordOrModifier(builder.tokenText)
                    if (keyword != null) {
                        builder.remapCurrentToken(keyword)
                        errorAndAdvance("Keyword cannot be used as a reference")
                    } else {
                        val reference = mark()
                        expectIdentifierWithRemap("Expecting a name")
                        reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
                    }
                }

                entry.done(KotlinSyntaxElementTypes.SHORT_STRING_TEMPLATE_ENTRY)
            }
            KotlinSyntaxTokenIds.LONG_TEMPLATE_ENTRY_START -> {
                val longTemplateEntry = mark()

                advance() // LONG_TEMPLATE_ENTRY_START

                while (!eof()) {
                    val offset = builder.currentOffset

                    parseExpression()

                    if (at(KotlinSyntaxElementTypes.LONG_TEMPLATE_ENTRY_END)) {
                        advance()
                        break
                    } else {
                        error("Expecting '}'")
                        if (offset == builder.currentOffset) {
                            // Prevent hang if can't advance with parseExpression()
                            advance()
                        }
                    }
                }

                longTemplateEntry.done(KotlinSyntaxElementTypes.LONG_STRING_TEMPLATE_ENTRY)
            }
            else -> {
                errorAndAdvance("Unexpected token in a string template")
            }
        }
    }

    /*
     * when
     *   : "when" ("(" (modifiers "val" SimpleName "=")? element ")")? "{"
     *         whenEntry*
     *     "}"
     *   ;
     */
    private fun parseWhen() {
        require(at(WHEN_KEYWORD))

        val whenMark = mark()

        advance() // WHEN_KEYWORD

        // Parse condition
        builder.disableNewlines()
        if (at(KotlinSyntaxElementTypes.LPAR)) {
            builder.advanceLexer() // Skip LPAR

            val atWhenStart = mark()
            kotlinParsing.parseAnnotationsList(EQ_RPAR_SET)
            if (at(VAL_KEYWORD) || at(VAR_KEYWORD)) {
                val declType = kotlinParsing.parseProperty(KotlinParsing.DeclarationParsingMode.LOCAL)

                atWhenStart.done(declType)
                atWhenStart.setCustomEdgeTokenBinders(PrecedingDocCommentsBinder, TrailingCommentsBinder)
            } else {
                atWhenStart.rollbackTo()
                parseExpression()
            }

            expect(KotlinSyntaxElementTypes.RPAR, "Expecting ')'")
        }
        builder.restoreNewlinesState()

        // Parse when block
        builder.enableNewlines()
        if (expect(KotlinSyntaxElementTypes.LBRACE, "Expecting '{'")) {
            while (!eof() && !at(KotlinSyntaxElementTypes.RBRACE)) {
                parseWhenEntry()
            }

            expect(KotlinSyntaxElementTypes.RBRACE, "Expecting '}'")
        }
        builder.restoreNewlinesState()

        whenMark.done(KotlinSyntaxElementTypes.WHEN)
    }

    /*
     * whenEntry
     *   // TODO : consider empty after ->
     *   : whenCondition{","} whenEntryGuard? "->" element SEMI
     *   : "else" whenEntryGuard? "->" element SEMI
     *   ;
     */
    private fun parseWhenEntry() {
        val entry = mark()

        if (at(ELSE_KEYWORD)) {
            advance() // ELSE_KEYWORD

            parseWhenEntryGuardOrSuggest()

            if (!at(KotlinSyntaxElementTypes.ARROW)) {
                errorUntil(
                    "Expecting '->'",
                    syntaxElementTypeSetOf(KotlinSyntaxElementTypes.ARROW, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.EOL_OR_SEMICOLON)
                )
            }

            if (at(KotlinSyntaxElementTypes.ARROW)) {
                advance() // ARROW

                if (atSetWithRemap(WHEN_CONDITION_RECOVERY_SET)) {
                    error("Expecting an element")
                } else {
                    parseControlStructureBody()
                }
            } else if (at(KotlinSyntaxElementTypes.LBRACE)) { // no arrow, probably it's simply missing
                parseControlStructureBody()
            } else if (!atSetWithRemap(WHEN_CONDITION_RECOVERY_SET)) {
                errorAndAdvance("Expecting '->'")
            }
        } else {
            parseWhenEntryNotElse()
        }

        entry.done(KotlinSyntaxElementTypes.WHEN_ENTRY)
        consumeIfSemicolon()
    }

    /*
     * : whenCondition{","} whenEntryGuard? "->" element SEMI
     */
    private fun parseWhenEntryNotElse() {
        while (true) {
            while (at(KotlinSyntaxElementTypes.COMMA)) errorAndAdvance("Expecting a when-condition")
            parseWhenCondition()
            if (!at(KotlinSyntaxElementTypes.COMMA)) break
            advance() // COMMA
            if (at(KotlinSyntaxElementTypes.ARROW)) {
                break
            }
        }

        parseWhenEntryGuardOrSuggest()

        expect(KotlinSyntaxElementTypes.ARROW, "Expecting '->'", WHEN_CONDITION_RECOVERY_SET)
        if (atSetWithRemap(WHEN_CONDITION_RECOVERY_SET)) {
            error("Expecting an element")
        } else {
            parseControlStructureBody()
        }
        // SEMI is consumed in parseWhenEntry
    }

    /*
     * whenCondition
     *   : expression
     *   : ("in" | "!in") expression
     *   : ("is" | "!is") isRHS
     *   ;
     */
    private fun parseWhenCondition() {
        val condition = mark()
        builder.disableNewlines()
        when (tokenId) {
            KotlinSyntaxTokenIds.IN_MODIFIER,
            KotlinSyntaxTokenIds.NOT_IN,
                -> {
                val mark = mark()
                advance() // IN_KEYWORD or NOT_IN
                mark.done(KotlinSyntaxElementTypes.OPERATION_REFERENCE)

                if (atSetWithRemap(WHEN_CONDITION_RECOVERY_SET_WITH_ARROW)) {
                    error("Expecting an element")
                } else {
                    parseExpression()
                }
                condition.done(KotlinSyntaxElementTypes.WHEN_CONDITION_IN_RANGE)
            }
            KotlinSyntaxTokenIds.IS_KEYWORD,
            KotlinSyntaxTokenIds.NOT_IS,
                -> {
                advance() // IS_KEYWORD or NOT_IS

                if (atSetWithRemap(WHEN_CONDITION_RECOVERY_SET_WITH_ARROW)) {
                    error("Expecting a type")
                } else {
                    kotlinParsing.parseTypeRef()
                }
                condition.done(KotlinSyntaxElementTypes.WHEN_CONDITION_IS_PATTERN)
            }
            KotlinSyntaxTokenIds.RBRACE,
            KotlinSyntaxTokenIds.ELSE_KEYWORD,
            KotlinSyntaxTokenIds.ARROW,
            KotlinSyntaxTokenIds.DOT,
                -> {
                error("Expecting an expression, is-condition or in-condition")
                condition.done(KotlinSyntaxElementTypes.WHEN_CONDITION_EXPRESSION)
            }
            else -> {
                parseExpression()
                condition.done(KotlinSyntaxElementTypes.WHEN_CONDITION_EXPRESSION)
            }
        }
        builder.restoreNewlinesState()
    }

    private fun parseWhenEntryGuardOrSuggest() {
        when (tokenId) {
            KotlinSyntaxTokenIds.ANDAND -> {
                errorUntil(
                    "Unexpected '&&', use 'if' to introduce additional conditions; see https://kotl.in/guards-in-when",
                    syntaxElementTypeSetOf(
                        KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE, KotlinSyntaxElementTypes.ARROW
                    )
                )
            }
            KotlinSyntaxTokenIds.IF_KEYWORD -> {
                parseWhenEntryGuard()
            }
        }
    }

    /*
     * whenEntryGuard
     *   : "if" expression
     *   ;
     */
    private fun parseWhenEntryGuard() {
        require(at(IF_KEYWORD))

        val guard = mark()
        advance() // IF_KEYWORD
        parseExpression()
        guard.done(KotlinSyntaxElementTypes.WHEN_ENTRY_GUARD)
    }

    /*
     * arrayAccess
     *   : "[" element{","} "]"
     *   ;
     */
    private fun parseArrayAccess() {
        parseAsCollectionLiteralExpression(KotlinSyntaxElementTypes.INDICES, false, "Expecting an index element")
    }

    /*
     * collectionLiteral
     *   : "[" element{","}? "]"
     *   ;
     */
    private fun parseCollectionLiteralExpression() {
        parseAsCollectionLiteralExpression(KotlinSyntaxElementTypes.COLLECTION_LITERAL_EXPRESSION, true, "Expecting an element")
    }

    private fun parseAsCollectionLiteralExpression(nodeType: SyntaxElementType, canBeEmpty: Boolean, missingElementErrorMessage: String) {
        require(at(KotlinSyntaxElementTypes.LBRACKET))

        val innerExpressions = mark()

        builder.disableNewlines()
        advance() // LBRACKET

        if (!canBeEmpty && at(KotlinSyntaxElementTypes.RBRACKET)) {
            error(missingElementErrorMessage)
        } else {
            parseInnerExpressions(missingElementErrorMessage)
        }

        expect(KotlinSyntaxElementTypes.RBRACKET, "Expecting ']'")
        builder.restoreNewlinesState()

        innerExpressions.done(nodeType)
    }

    private fun parseInnerExpressions(missingElementErrorMessage: String) {
        while (true) {
            if (at(KotlinSyntaxElementTypes.RBRACKET)) {
                break
            }
            parseExpression(missingElementErrorMessage)

            if (!at(KotlinSyntaxElementTypes.COMMA)) {
                break
            }
            advance() // COMMA
        }
    }

    fun parseContractDescriptionBlock() {
        require(atWithRemap(KotlinSyntaxElementTypes.CONTRACT_KEYWORD))

        advance() // CONTRACT_KEYWORD

        parseContractEffectList()
    }

    private fun parseContractEffectList() {
        val block = mark()

        expect(KotlinSyntaxElementTypes.LBRACKET, "Expecting '['")
        builder.enableNewlines()

        parseContractEffects()

        expect(KotlinSyntaxElementTypes.RBRACKET, "Expecting ']'")
        builder.restoreNewlinesState()

        block.done(KotlinSyntaxElementTypes.CONTRACT_EFFECT_LIST)
    }

    private fun parseContractEffects() {
        while (true) {
            if (at(KotlinSyntaxElementTypes.COMMA)) errorAndAdvance("Expecting a contract effect")
            if (at(KotlinSyntaxElementTypes.RBRACKET)) {
                break
            }
            val effect = mark()
            parseExpression()
            effect.done(KotlinSyntaxElementTypes.CONTRACT_EFFECT)

            if (!at(KotlinSyntaxElementTypes.COMMA)) break
            advance() // COMMA
        }
    }

    /*
     * SimpleName
     */
    fun parseSimpleNameExpression() {
        val simpleName = mark()
        expectIdentifierWithRemap("Expecting an identifier")
        simpleName.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
    }

    /*
     * modifiers declarationRest
     */
    private fun parseLocalDeclaration(rollbackIfDefinitelyNotExpression: Boolean, isScriptTopLevel: Boolean): Boolean {
        val decl = mark()
        val detector = KotlinParsing.ModifierDetector()
        kotlinParsing.parseModifierList(detector, emptySyntaxElementTypeSet(), localDeclaration = true)

        val declType = parseLocalDeclarationRest(detector, rollbackIfDefinitelyNotExpression, isScriptTopLevel)

        if (declType != null) {
            // we do not attach preceding comments (non-doc) to local variables because they are likely commenting a few statements below
            closeDeclarationWithCommentBinders(
                decl, declType,
                declType !== KotlinSyntaxElementTypes.PROPERTY && declType !== KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION
            )
            return true
        } else {
            decl.rollbackTo()
            return false
        }
    }

    /*
     * functionLiteral  // one can use "it" as a parameter name
     *   : "{" expressions "}"
     *   : "{" (modifiers SimpleName (":" type)?){","} "->" statements "}"
     *   ;
     */
    private fun parseFunctionLiteral() {
        parseFunctionLiteral(preferBlock = false, collapse = true)
    }

    /**
     * If it has no ->, it's a block, otherwise a function literal
     *
     * Please update [org.jetbrains.kotlin.kmp.parser.KotlinBlockLazyParser.isReparseableBlock] if any changes occurs!
     */
    fun parseFunctionLiteral(preferBlock: Boolean, collapse: Boolean) {
        require(at(KotlinSyntaxElementTypes.LBRACE))

        val literalExpression = mark()

        val literal = mark()

        builder.enableNewlines()
        advance() // LBRACE

        var paramsFound = false

        when (tokenId) {
            KotlinSyntaxTokenIds.ARROW -> {
                //   { -> ...}
                mark().done(KotlinSyntaxElementTypes.VALUE_PARAMETER_LIST)
                advance() // ARROW
                paramsFound = true
            }
            KotlinSyntaxTokenIds.IDENTIFIER, KotlinSyntaxTokenIds.COLON, KotlinSyntaxTokenIds.LPAR, KotlinSyntaxTokenIds.LBRACKET -> {
                // Try to parse a simple name list followed by an ARROW
                //   {a -> ...}
                //   {a, b -> ...}
                //   {(a, b) -> ... }
                val rollbackMarker = mark()
                val nextToken = lookahead(1)
                val preferParamsToExpressions = (nextToken === KotlinSyntaxElementTypes.COMMA || nextToken === KotlinSyntaxElementTypes.COLON)
                parseFunctionLiteralParameterList()

                paramsFound = rollbackOrDropArrow(rollbackMarker, preferParamsToExpressions)
            }
        }

        if (!paramsFound && preferBlock) {
            literal.drop()
            parseStatements()
            expect(KotlinSyntaxElementTypes.RBRACE, "Expecting '}'")
            literalExpression.done(KotlinSyntaxElementTypes.BLOCK)
            builder.restoreNewlinesState()

            return
        }

        if (collapse && isLazy) {
            kotlinParsing.advanceBalancedBlock()
            literal.done(KotlinSyntaxElementTypes.FUNCTION_LITERAL)
            literalExpression.collapse(KotlinSyntaxElementTypes.LAMBDA_EXPRESSION)
        } else {
            val body = mark()
            parseStatements()

            body.done(KotlinSyntaxElementTypes.BLOCK)
            body.setCustomEdgeTokenBinders(PRECEDING_ALL_COMMENTS_BINDER, TRAILING_ALL_COMMENTS_BINDER)

            expect(KotlinSyntaxElementTypes.RBRACE, "Expecting '}'")
            literal.done(KotlinSyntaxElementTypes.FUNCTION_LITERAL)
            literalExpression.done(KotlinSyntaxElementTypes.LAMBDA_EXPRESSION)
        }

        builder.restoreNewlinesState()
    }

    private fun rollbackOrDropArrow(rollbackMarker: SyntaxTreeBuilder.Marker, preferParamsToExpressions: Boolean): Boolean {
        if (at(KotlinSyntaxElementTypes.ARROW)) {
            advance() // dropAt
            rollbackMarker.drop()
            return true
        } else if (preferParamsToExpressions && at(KotlinSyntaxElementTypes.RBRACE)) {
            rollbackMarker.drop()
            expect(KotlinSyntaxElementTypes.ARROW, "An -> is expected")
            return true
        }

        rollbackMarker.rollbackTo()
        return false
    }

    /*
     * lambdaParameter{","}
     *
     * lambdaParameter
     *   : variableDeclarationEntry
     *   : multipleVariableDeclarations (":" type)?
     */
    private fun parseFunctionLiteralParameterList() {
        val parameterList = mark()

        while (!eof()) {
            if (at(KotlinSyntaxElementTypes.ARROW)) {
                break
            }
            val parameter = mark()

            when (tokenId) {
                KotlinSyntaxTokenIds.COLON -> {
                    error("Expecting parameter name")
                }
                KotlinSyntaxTokenIds.LPAR, KotlinSyntaxTokenIds.LBRACKET -> {
                    val destructuringDeclaration = mark()
                    kotlinParsing.parseMultiDeclarationEntry(
                        TOKEN_SET_TO_FOLLOW_AFTER_DESTRUCTURING_DECLARATION_IN_LAMBDA,
                        TOKEN_SET_TO_FOLLOW_AFTER_DESTRUCTURING_DECLARATION_IN_LAMBDA_RECOVERY,
                        // No var in lambda parameter destructuring
                        if(lookahead(1) == VAL_KEYWORD) MultiDeclarationMode.FullValOnly else MultiDeclarationMode.Short,
                    )
                    destructuringDeclaration.done(KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION)
                }
                else -> {
                    expectIdentifierWithRemap("Expecting parameter name", ARROW_SET)
                }
            }

            if (at(KotlinSyntaxElementTypes.COLON)) {
                advance() // COLON
                kotlinParsing.parseTypeRef(ARROW_COMMA_SET)
            }
            parameter.done(KotlinSyntaxElementTypes.VALUE_PARAMETER)

            when (tokenId) {
                KotlinSyntaxTokenIds.ARROW -> {
                    break
                }
                KotlinSyntaxTokenIds.COMMA -> {
                    advance() // COMMA
                }
                else -> {
                    error("Expecting '->' or ','")
                    break
                }
            }
        }

        parameterList.done(KotlinSyntaxElementTypes.VALUE_PARAMETER_LIST)
    }

    /*
     * expressions
     *   : SEMI* statement{SEMI+} SEMI*
     */
    fun parseStatements(isScriptTopLevel: Boolean = false) {
        while (at(KotlinSyntaxElementTypes.SEMICOLON)) {
            advance()
        }

        while (!eof() && !at(KotlinSyntaxElementTypes.RBRACE)) {
            if (!atSetWithRemap(STATEMENT_FIRST)) {
                errorAndAdvance("Expecting an element")
            }

            if (atSetWithRemap(STATEMENT_FIRST)) {
                parseStatement(isScriptTopLevel)
            }

            when (tokenId) {
                KotlinSyntaxTokenIds.SEMICOLON -> {
                    while (at(KotlinSyntaxElementTypes.SEMICOLON)) {
                        advance()
                    }
                }
                KotlinSyntaxTokenIds.RBRACE -> {
                    break
                }
                else -> {
                    if (!isScriptTopLevel && !builder.newlineBeforeCurrentToken()) {
                        val severalStatementsError = "Unexpected tokens (use ';' to separate expressions on the same line)"

                        if (atSetWithRemap(STATEMENT_NEW_LINE_QUICK_RECOVERY_SET)) {
                            error(severalStatementsError)
                        } else {
                            errorUntil(
                                severalStatementsError,
                                syntaxElementTypeSetOf(KotlinSyntaxElementTypes.EOL_OR_SEMICOLON, KotlinSyntaxElementTypes.LBRACE, KotlinSyntaxElementTypes.RBRACE)
                            )
                        }
                    }
                }
            }
        }
    }

    /*
     * statement
     *  : declaration
     *  : blockLevelExpression
     *  ;
     */
    private fun parseStatement(isScriptTopLevel: Boolean) {
        if (!parseLocalDeclaration(rollbackIfDefinitelyNotExpression = false, isScriptTopLevel = isScriptTopLevel)) {
            if (!atSetWithRemap(EXPRESSION_FIRST)) {
                errorAndAdvance("Expecting a statement")
            } else if (isScriptTopLevel) {
                val scriptInitializer = mark()
                parseBlockLevelExpression()
                scriptInitializer.done(KotlinSyntaxElementTypes.SCRIPT_INITIALIZER)
            } else {
                parseBlockLevelExpression()
            }
        }
    }

    /*
     * blockLevelExpression
     *  : annotations + ("\n")+ expression
     *  ;
     */
    fun parseBlockLevelExpression() {
        if (at(KotlinSyntaxElementTypes.AT)) {
            val expression = mark()
            kotlinParsing.parseAnnotations(KotlinParsing.AnnotationParsingMode.DEFAULT)

            if (!builder.newlineBeforeCurrentToken()) {
                expression.rollbackTo()
                parseExpression()
                return
            }

            parseBlockLevelExpression()
            expression.done(KotlinSyntaxElementTypes.ANNOTATED_EXPRESSION)
            return
        }

        parseExpression()
    }

    /*
     * declaration
     *   : function
     *   : property
     *   : extension
     *   : class
     *   : typeAlias
     *   : object
     *   ;
     */
    private fun parseLocalDeclarationRest(
        modifierDetector: KotlinParsing.ModifierDetector,
        failIfDefinitelyNotExpression: Boolean,
        isScriptTopLevel: Boolean,
    ): SyntaxElementType? {
        val keywordToken = tt()
        if (failIfDefinitelyNotExpression) {
            if (keywordToken !== FUN_MODIFIER) return null

            return kotlinParsing.parseFunction(failIfIdentifierExists = true)
        }

        if (keywordToken === OBJECT_KEYWORD) {
            // Object expression may appear at the statement position: should parse it
            // as expression instead of object declaration
            // sample:
            // {
            //   object : Thread() {
            //   }
            // }
            val lookahead = lookahead(1)
            if (lookahead === KotlinSyntaxElementTypes.COLON || lookahead === KotlinSyntaxElementTypes.LBRACE) {
                return null
            }
        }

        return kotlinParsing.parseCommonDeclaration(
            modifierDetector, KotlinParsing.NameParsingMode.REQUIRED,
            if (isScriptTopLevel) KotlinParsing.DeclarationParsingMode.SCRIPT_TOPLEVEL else KotlinParsing.DeclarationParsingMode.LOCAL
        )
    }

    /*
     * doWhile
     *   : "do" element "while" "(" element ")"
     *   ;
     */
    private fun parseDoWhile() {
        require(at(DO_KEYWORD))

        val loop = mark()

        advance() // DO_KEYWORD

        if (!at(WHILE_KEYWORD)) {
            parseLoopBody()
        }

        if (expect(WHILE_KEYWORD, "Expecting 'while' followed by a post-condition")) {
            parseCondition()
        }

        loop.done(KotlinSyntaxElementTypes.DO_WHILE)
    }

    /*
     * while
     *   : "while" "(" element ")" element
     *   ;
     */
    private fun parseWhile() {
        require(at(WHILE_KEYWORD))

        val loop = mark()

        advance() // WHILE_KEYWORD

        parseCondition()

        parseLoopBody()

        loop.done(KotlinSyntaxElementTypes.WHILE)
    }

    /*
     * for
     *   : "for" "(" annotations ("val" | "var")? (multipleVariableDeclarations | variableDeclarationEntry) "in" expression ")" expression
     *   ;
     *
     *   TODO: empty loop body (at the end of the block)?
     */
    private fun parseFor() {
        require(at(FOR_KEYWORD))

        val loop = mark()

        advance() // FOR_KEYWORD

        if (expect(KotlinSyntaxElementTypes.LPAR, "Expecting '(' to open a loop range", EXPRESSION_FIRST)) {
            builder.disableNewlines()

            if (!at(KotlinSyntaxElementTypes.RPAR)) {
                val parameter = mark()

                if (!at(IN_MODIFIER)) {
                    kotlinParsing.parseModifierListWithoutContextParameters(IN_KEYWORD_R_PAR_COLON_SET)
                }

                if (at(VAL_KEYWORD) || at(VAR_KEYWORD)) {
                    advance()
                }

                if (at(KotlinSyntaxElementTypes.LPAR) || at(KotlinSyntaxElementTypes.LBRACKET)) {
                    val destructuringDeclaration = mark()
                    kotlinParsing.parseMultiDeclarationEntry(
                        IN_KEYWORD_L_BRACE_SET,
                        IN_KEYWORD_L_BRACE_RECOVERY_SET,
                        // No var in destructured loop parameter
                        if (lookahead(1) == VAL_KEYWORD) MultiDeclarationMode.FullValOnly else MultiDeclarationMode.Short,
                    )
                    destructuringDeclaration.done(KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION)
                } else {
                    expectIdentifierWithRemap("Expecting a variable name", COLON_IN_KEYWORD_SET)

                    if (at(KotlinSyntaxElementTypes.COLON)) {
                        advance() // COLON
                        kotlinParsing.parseTypeRef(IN_KEYWORD_SET)
                    }
                }
                parameter.done(KotlinSyntaxElementTypes.VALUE_PARAMETER)

                if (expect(IN_MODIFIER, "Expecting 'in'", L_PAR_L_BRACE_R_PAR_SET)) {
                    val range = mark()
                    parseExpression()
                    range.done(KotlinSyntaxElementTypes.LOOP_RANGE)
                }
            } else {
                error("Expecting a variable name")
            }

            if (at(KotlinSyntaxElementTypes.RPAR)) {
                advance() // expectation
            } else {
                error("Expecting ')'")
            }

            builder.restoreNewlinesState()
        }

        parseLoopBody()

        loop.done(KotlinSyntaxElementTypes.FOR)
    }

    private fun parseControlStructureBody() {
        if (!parseAnnotatedLambda(preferBlock = true)) {
            parseBlockLevelExpression()
        }
    }

    /*
     * element
     */
    private fun parseLoopBody() {
        val body = mark()
        if (!at(KotlinSyntaxElementTypes.SEMICOLON)) {
            parseControlStructureBody()
        }
        body.done(KotlinSyntaxElementTypes.BODY)
    }

    /*
     * try
     *   : "try" block catchBlock* finallyBlock?
     *   ;
     * catchBlock
     *   : "catch" "(" annotations SimpleName ":" userType ")" block
     *   ;
     *
     * finallyBlock
     *   : "finally" block
     *   ;
     */
    private fun parseTry() {
        require(at(TRY_KEYWORD))

        val tryExpression = mark()

        advance() // TRY_KEYWORD

        kotlinParsing.parseBlock()

        var catchOrFinally = false
        while (atWithRemap(KotlinSyntaxElementTypes.CATCH_KEYWORD)) {
            catchOrFinally = true
            val catchBlock = mark()
            advance() // CATCH_KEYWORD

            if (atSetWithRemap(TRY_CATCH_RECOVERY_TOKEN_SET)) {
                error("Expecting exception variable declaration")
            } else {
                val parameters = mark()
                expect(KotlinSyntaxElementTypes.LPAR, "Expecting '('", TRY_CATCH_RECOVERY_TOKEN_SET)
                if (!atSetWithRemap(TRY_CATCH_RECOVERY_TOKEN_SET)) {
                    kotlinParsing.parseValueParameter(typeRequired = true)
                    if (at(KotlinSyntaxElementTypes.COMMA)) {
                        advance() // trailing comma
                    }
                    expect(KotlinSyntaxElementTypes.RPAR, "Expecting ')'", TRY_CATCH_RECOVERY_TOKEN_SET)
                } else {
                    error("Expecting exception variable declaration")
                }
                parameters.done(KotlinSyntaxElementTypes.VALUE_PARAMETER_LIST)
            }

            if (at(KotlinSyntaxElementTypes.LBRACE)) {
                kotlinParsing.parseBlock()
            } else {
                error("Expecting a block: { ... }")
            }
            catchBlock.done(KotlinSyntaxElementTypes.CATCH)
        }

        if (atWithRemap(KotlinSyntaxElementTypes.FINALLY_KEYWORD)) {
            catchOrFinally = true
            val finallyBlock = mark()

            advance() // FINALLY_KEYWORD

            kotlinParsing.parseBlock()

            finallyBlock.done(KotlinSyntaxElementTypes.FINALLY)
        }

        if (!catchOrFinally) {
            error("Expecting 'catch' or 'finally'")
        }

        tryExpression.done(KotlinSyntaxElementTypes.TRY)
    }

    /*
     * if
     *   : "if" "(" element ")" element SEMI? ("else" element)?
     *   ;
     */
    private fun parseIf() {
        require(at(IF_KEYWORD))

        val marker = mark()

        advance() //IF_KEYWORD

        parseCondition()

        val thenBranch = mark()
        if (!at(ELSE_KEYWORD) && !at(KotlinSyntaxElementTypes.SEMICOLON)) {
            parseControlStructureBody()
        }
        if (at(KotlinSyntaxElementTypes.SEMICOLON) && lookahead(1) === ELSE_KEYWORD) {
            advance() // SEMICOLON
        }
        thenBranch.done(KotlinSyntaxElementTypes.THEN)

        // lookahead for arrow is needed to prevent capturing of whenEntry like "else -> "
        if (at(ELSE_KEYWORD) && lookahead(1) !== KotlinSyntaxElementTypes.ARROW) {
            advance() // ELSE_KEYWORD

            val elseBranch = mark()
            if (!at(KotlinSyntaxElementTypes.SEMICOLON)) {
                parseControlStructureBody()
            }
            elseBranch.done(KotlinSyntaxElementTypes.ELSE)
        }

        marker.done(KotlinSyntaxElementTypes.IF)
    }

    /*
     * "(" element ")"
     */
    private fun parseCondition() {
        builder.disableNewlines()

        if (expect(KotlinSyntaxElementTypes.LPAR, "Expecting a condition in parentheses '(...)'", EXPRESSION_FIRST)) {
            val condition = mark()
            parseExpression()
            condition.done(KotlinSyntaxElementTypes.CONDITION)
            expect(KotlinSyntaxElementTypes.RPAR, "Expecting ')")
        }

        builder.restoreNewlinesState()
    }

    /*
     * : "continue" getEntryPoint?
     * : "break" getEntryPoint?
     */
    private fun parseJump(type: SyntaxElementType) {
        require(at(BREAK_KEYWORD) || at(CONTINUE_KEYWORD))

        val marker = mark()

        advance() // BREAK_KEYWORD or CONTINUE_KEYWORD

        parseLabelReferenceWithNoWhitespace()

        marker.done(type)
    }

    /*
     * "return" getEntryPoint? element?
     */
    private fun parseReturn() {
        require(at(RETURN_KEYWORD))

        val returnExpression = mark()

        advance() // RETURN_KEYWORD

        parseLabelReferenceWithNoWhitespace()

        if (atSetWithRemap(EXPRESSION_FIRST) && !at(KotlinSyntaxElementTypes.EOL_OR_SEMICOLON)) parseExpression()

        returnExpression.done(KotlinSyntaxElementTypes.RETURN)
    }

    /*
     * labelReference?
     */
    private fun parseLabelReferenceWithNoWhitespace() {
        if (at(KotlinSyntaxElementTypes.AT) && !builder.newlineBeforeCurrentToken()) {
            if (KotlinSyntaxElementTypes.WHITE_SPACE_OR_COMMENT_BIT_SET.contains(builder.rawLookup(-1))) {
                error("There should be no space or comments before '@' in label reference")
            }
            parseLabelReference()
        }
    }

    /*
     * IDENTIFIER "@"
     */
    fun parseLabelDefinition() {
        require(this.isAtLabelDefinitionOrMissingIdentifier) { "Callers must check that current token is IDENTIFIER followed with '@'" }

        val labelWrap = mark()
        val mark = mark()

        if (at(KotlinSyntaxElementTypes.AT)) {
            errorAndAdvance("Expecting identifier before '@' in label definition")
            labelWrap.drop()
            mark.drop()
            return
        }

        advance() // IDENTIFIER
        advance() // AT

        mark.done(KotlinSyntaxElementTypes.LABEL)

        labelWrap.done(KotlinSyntaxElementTypes.LABEL_QUALIFIER)
    }

    /*
     * "@" IDENTIFIER
     */
    private fun parseLabelReference() {
        require(at(KotlinSyntaxElementTypes.AT))

        val labelWrap = mark()

        val mark = mark()

        if (builder.rawLookup(1) !== KotlinSyntaxElementTypes.IDENTIFIER) {
            errorAndAdvance("Label must be named") // AT
            labelWrap.drop()
            mark.drop()
            return
        }

        advance() // AT
        advance() // IDENTIFIER

        mark.done(KotlinSyntaxElementTypes.LABEL)

        labelWrap.done(KotlinSyntaxElementTypes.LABEL_QUALIFIER)
    }

    /*
     * : "throw" element
     */
    private fun parseThrow() {
        require(at(THROW_KEYWORD))

        val marker = mark()

        advance() // THROW_KEYWORD

        parseExpression()

        marker.done(KotlinSyntaxElementTypes.THROW)
    }

    /*
     * "(" expression ")"
     */
    private fun parseParenthesizedExpression() {
        require(at(KotlinSyntaxElementTypes.LPAR))

        val mark = mark()

        builder.disableNewlines()
        advance() // LPAR
        if (at(KotlinSyntaxElementTypes.RPAR)) {
            error("Expecting an expression")
        } else {
            parseExpression()
        }

        expect(KotlinSyntaxElementTypes.RPAR, "Expecting ')'")
        builder.restoreNewlinesState()

        mark.done(KotlinSyntaxElementTypes.PARENTHESIZED)
    }

    /*
     * "this" label?
     */
    private fun parseThisExpression() {
        require(at(THIS_KEYWORD))
        val mark = mark()

        val thisReference = mark()
        advance() // THIS_KEYWORD
        thisReference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)

        parseLabelReferenceWithNoWhitespace()

        mark.done(KotlinSyntaxElementTypes.THIS_EXPRESSION)
    }

    /*
     * "this" ("<" type ">")? label?
     */
    private fun parseSuperExpression() {
        require(at(SUPER_KEYWORD))
        val mark = mark()

        val superReference = mark()
        advance() // SUPER_KEYWORD
        superReference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)

        if (at(KotlinSyntaxElementTypes.LT)) {
            // This may be "super < foo" or "super<foo>", thus the backtracking
            val supertype = mark()

            builder.disableNewlines()
            advance() // LT

            kotlinParsing.parseTypeRef()

            if (at(KotlinSyntaxElementTypes.GT)) {
                advance() // GT
                supertype.drop()
            } else {
                supertype.rollbackTo()
            }
            builder.restoreNewlinesState()
        }
        parseLabelReferenceWithNoWhitespace()

        mark.done(KotlinSyntaxElementTypes.SUPER_EXPRESSION)
    }

    /*
     * valueArguments
     *   : "(" (SimpleName "=")? "*"? element{","} ")"
     *   ;
     */
    fun parseValueArgumentList() {
        val list = mark()

        builder.disableNewlines()

        if (expect(KotlinSyntaxElementTypes.LPAR, "Expecting an argument list", EXPRESSION_FOLLOW)) {
            if (!at(KotlinSyntaxElementTypes.RPAR)) {
                while (true) {
                    parseValueArgument()
                    if (at(KotlinSyntaxElementTypes.COLON) && lookahead(1) === KotlinSyntaxElementTypes.IDENTIFIER) {
                        errorAndAdvance("Unexpected type specification", 2)
                    }
                    if (!at(KotlinSyntaxElementTypes.COMMA)) {
                        if (atSetWithRemap(EXPRESSION_FIRST)) {
                            error("Expecting ','")
                            continue
                        } else {
                            break
                        }
                    }
                    advance() // COMMA
                    if (at(KotlinSyntaxElementTypes.RPAR)) {
                        break
                    }
                }
            }

            expect(KotlinSyntaxElementTypes.RPAR, "Expecting ')'", EXPRESSION_FOLLOW)
        }

        builder.restoreNewlinesState()

        list.done(KotlinSyntaxElementTypes.VALUE_ARGUMENT_LIST)
    }

    /*
     * (SimpleName "=")? "*"? element
     */
    private fun parseValueArgument() {
        val argument = mark()
        if (atWithRemap(KotlinSyntaxElementTypes.IDENTIFIER) && lookahead(1) === KotlinSyntaxElementTypes.EQ) {
            val argName = mark()
            val reference = mark()
            advance() // IDENTIFIER
            reference.done(KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
            argName.done(KotlinSyntaxElementTypes.VALUE_ARGUMENT_NAME)
            advance() // EQ
        }
        if (at(KotlinSyntaxElementTypes.MUL)) {
            advance() // MUL
        }
        parseExpression("Expecting an argument")
        argument.done(KotlinSyntaxElementTypes.VALUE_ARGUMENT)
    }

    /*
     * "object" (":" delegationSpecifier{","})? classBody // Cannot make class body optional: foo(object : F, A)
     */
    fun parseObjectLiteral() {
        val literal = mark()
        val declaration = mark()
        // Body is not optional because of foo(object : A, B).
        // Object expressions keep the regular parsing of primary constructor modifiers on the next line.
        kotlinParsing.parseObject(
            KotlinParsing.NameParsingMode.PROHIBITED, optionalBody = false, KotlinParsing.DeclarationParsingMode.MEMBER_OR_TOPLEVEL
        )
        declaration.done(KotlinSyntaxElementTypes.OBJECT_DECLARATION)
        literal.done(KotlinSyntaxElementTypes.OBJECT_LITERAL)
    }

    private fun parseOneTokenExpression(type: SyntaxElementType) {
        val mark = mark()
        advance()
        mark.done(type)
    }

    override fun create(builder: SemanticWhitespaceAwareSyntaxBuilder): KotlinParsing {
        return kotlinParsing.create(builder)
    }

    private fun interruptedWithNewLine(): Boolean {
        return !ALLOW_NEWLINE_OPERATIONS.contains(tt()) && builder.newlineBeforeCurrentToken()
    }
}
