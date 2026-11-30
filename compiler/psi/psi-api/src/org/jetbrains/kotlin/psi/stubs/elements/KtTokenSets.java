/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.elements;

import com.intellij.psi.tree.TokenSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.psi.KtImplementationDetail;

import static org.jetbrains.kotlin.KtNodeTypes.*;

public interface KtTokenSets {
    @NotNull
    TokenSet DECLARATION_TYPES =
            TokenSet.create(
                    CLASS, OBJECT_DECLARATION, FUN, PROPERTY, DESTRUCTURING_DECLARATION,
                    TYPEALIAS, CLASS_INITIALIZER, SECONDARY_CONSTRUCTOR, ENUM_ENTRY, SCRIPT_INITIALIZER
            );

    @NotNull TokenSet DECLARATION_AND_COMPANION_BLOCK_TYPES = TokenSet.orSet(DECLARATION_TYPES, TokenSet.create(COMPANION_BLOCK));
    @NotNull TokenSet SUPER_TYPE_LIST_ENTRIES = TokenSet.create(DELEGATED_SUPER_TYPE_ENTRY, SUPER_TYPE_CALL_ENTRY, SUPER_TYPE_ENTRY);
    @NotNull TokenSet TYPE_ELEMENT_TYPES = TokenSet.create(USER_TYPE, NULLABLE_TYPE, FUNCTION_TYPE, DYNAMIC_TYPE, INTERSECTION_TYPE, UNION_TYPE);
    @NotNull TokenSet INSIDE_DIRECTIVE_EXPRESSIONS = TokenSet.create(REFERENCE_EXPRESSION, DOT_QUALIFIED_EXPRESSION);

    // typeArguments? valueArguments : typeArguments : arrayAccess
    @NotNull TokenSet POSTFIX_OPERATIONS = TokenSet.create(KtTokens.PLUSPLUS, KtTokens.MINUSMINUS, KtTokens.EXCLEXCL, KtTokens.DOT, KtTokens.SAFE_ACCESS, KtTokens.ERROR_SAFE_ACCESS);
    @NotNull TokenSet PREFIX_OPERATIONS = TokenSet.create(KtTokens.MINUS, KtTokens.PLUS, KtTokens.MINUSMINUS, KtTokens.PLUSPLUS, KtTokens.EXCL);

    /**
     * The set of expressions which are stub-based.
     */
    @KtImplementationDetail
    @NotNull
    TokenSet STUBBED_EXPRESSIONS = TokenSet.create(
            NULL,
            BOOLEAN_CONSTANT,
            FLOAT_CONSTANT,
            CHARACTER_CONSTANT,
            INTEGER_CONSTANT,

            REFERENCE_EXPRESSION,
            CALL_EXPRESSION,
            DOT_QUALIFIED_EXPRESSION,

            PREFIX_EXPRESSION,
            POSTFIX_EXPRESSION,
            BINARY_EXPRESSION,
            PARENTHESIZED,

            STRING_TEMPLATE,

            CLASS_LITERAL_EXPRESSION,

            COLLECTION_LITERAL_EXPRESSION,

            OBJECT_LITERAL
    );

    /**
     * The set of constant expressions.
     *
     * @deprecated Unused by the Kotlin compiler and the IntelliJ Kotlin plugin, so it will be removed.
     */
    @Deprecated
    @NotNull
    TokenSet CONSTANT_EXPRESSIONS = TokenSet.create(
            NULL,
            BOOLEAN_CONSTANT,
            FLOAT_CONSTANT,
            CHARACTER_CONSTANT,
            INTEGER_CONSTANT
    );
}
