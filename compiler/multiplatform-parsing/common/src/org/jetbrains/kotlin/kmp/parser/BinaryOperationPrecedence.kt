/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.parser

import com.intellij.platform.syntax.SyntaxElementType
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.SOFT_KEYWORDS_AND_MODIFIERS

enum class BinaryOperationPrecedence(val higherPriority: BinaryOperationPrecedence?, vararg val tokens: SyntaxElementType) {
    AS(null, KotlinSyntaxElementTypes.AS_KEYWORD, KotlinSyntaxElementTypes.AS_SAFE),
    MULTIPLICATIVE(AS, KotlinSyntaxElementTypes.MUL, KotlinSyntaxElementTypes.DIV, KotlinSyntaxElementTypes.PERC),
    ADDITIVE(MULTIPLICATIVE, KotlinSyntaxElementTypes.PLUS, KotlinSyntaxElementTypes.MINUS),
    RANGE(ADDITIVE, KotlinSyntaxElementTypes.RANGE, KotlinSyntaxElementTypes.RANGE_UNTIL),
    INFIX(RANGE, KotlinSyntaxElementTypes.IDENTIFIER),
    ELVIS(INFIX, KotlinSyntaxElementTypes.ELVIS),
    IN_OR_IS(ELVIS, KotlinSyntaxElementTypes.IN_MODIFIER, KotlinSyntaxElementTypes.NOT_IN, KotlinSyntaxElementTypes.IS_KEYWORD, KotlinSyntaxElementTypes.NOT_IS),
    COMPARISON(IN_OR_IS, KotlinSyntaxElementTypes.LT, KotlinSyntaxElementTypes.GT, KotlinSyntaxElementTypes.LTEQ, KotlinSyntaxElementTypes.GTEQ),
    EQUALITY(COMPARISON, KotlinSyntaxElementTypes.EQEQ, KotlinSyntaxElementTypes.EXCLEQ, KotlinSyntaxElementTypes.EQEQEQ, KotlinSyntaxElementTypes.EXCLEQEQEQ),
    CONJUNCTION(EQUALITY, KotlinSyntaxElementTypes.ANDAND),
    DISJUNCTION(CONJUNCTION, KotlinSyntaxElementTypes.OROR),
    ASSIGNMENT(DISJUNCTION, KotlinSyntaxElementTypes.EQ, KotlinSyntaxElementTypes.PLUSEQ, KotlinSyntaxElementTypes.MINUSEQ, KotlinSyntaxElementTypes.MULTEQ, KotlinSyntaxElementTypes.DIVEQ, KotlinSyntaxElementTypes.PERCEQ),
    ;

    companion object {
        /**
         * Defines a map, where each token is mapped on its binary precedence.
         *
         * It's used for fast lookup over binary precedences by a provided token.
         * It works with O(1) complexity in a given use-site instead of O(N) where N is a number of binary precedences (currently 12).
         */
        val TOKEN_TO_BINARY_PRECEDENCE_MAP_WITH_SOFT_IDENTIFIERS: Map<SyntaxElementType, BinaryOperationPrecedence> =
            getTokensToBinaryPrecedenceMap(includeSoftIdentifiers = true)

        val TOKEN_TO_BINARY_PRECEDENCE_MAP: Map<SyntaxElementType, BinaryOperationPrecedence> =
            getTokensToBinaryPrecedenceMap(includeSoftIdentifiers = false)

        private fun getTokensToBinaryPrecedenceMap(includeSoftIdentifiers: Boolean): Map<SyntaxElementType, BinaryOperationPrecedence> {
            val result = HashMap<SyntaxElementType, BinaryOperationPrecedence>()

            fun register(elementType: SyntaxElementType, precedence: BinaryOperationPrecedence) {
                val existingPrecedence = result.put(elementType, precedence)
                require(existingPrecedence == null) {
                    "All binary precedences have unique operations. The $elementType is already assigned to $existingPrecedence."
                }
            }

            for (entry in entries) {
                for (type in entry.tokens) {
                    register(type, entry)

                    if (type === KotlinSyntaxElementTypes.IDENTIFIER && includeSoftIdentifiers) {
                        // Soft keywords work as identifiers (it's actual for INFIX functions).
                        // However, they are being remapped to IDENTIFIER during parsing.
                        for (softKeyword in SOFT_KEYWORDS_AND_MODIFIERS) {
                            register(softKeyword, entry)
                        }
                    }
                }
            }

            return result
        }
    }
}