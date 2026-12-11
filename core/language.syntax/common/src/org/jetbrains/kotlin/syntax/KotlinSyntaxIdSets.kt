/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import kotlin.jvm.JvmExposeBoxed

/**
 * Tree-agnostic counterparts of PSI token sets (e.g., `KtTokens.MODALITY_MODIFIERS`, `psiUtil.UNWRAPPABLE_TOKEN_TYPES`).
 * Each set must contain the same elements as its PSI counterpart, which can't be referenced here.
 * The PSI sets are declared independently (they aren't built from these sets), and the consistency is checked by
 * `PsiKmpSyntaxIdsConsistencyTest`.
 *
 * A set is declared here only if it's needed by the code that is common for all parse trees: PSI, LightTree and KMP.
 *
 * The KMP syntax services (syntax checks, positioning strategies) should take a set from the first of the following places
 * that has it:
 * - `KotlinSyntaxElementTypes`, which declares the sets that are used by the KMP parser itself besides the syntax
 *   services.
 * - This object.
 * - Their own `SyntaxElementTypeSet`. A set isn't added here just for the LightTree and KMP implementations of the same
 *   functionality: the LightTree implementation uses the PSI token set and is going to be removed eventually.
 */
@OptIn(ExperimentalStdlibApi::class)
@JvmExposeBoxed
public object KotlinSyntaxIdSets {
    public val UNWRAPPABLE_TOKEN_TYPES: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxNodeTypeIds.PARENTHESIZED,
        KotlinSyntaxNodeTypeIds.LABELED_EXPRESSION,
        KotlinSyntaxNodeTypeIds.ANNOTATED_EXPRESSION
    )

    public val TYPE_ELEMENT_TYPES: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxNodeTypeIds.USER_TYPE,
        KotlinSyntaxNodeTypeIds.NULLABLE_TYPE,
        KotlinSyntaxNodeTypeIds.FUNCTION_TYPE,
        KotlinSyntaxNodeTypeIds.DYNAMIC_TYPE,
        KotlinSyntaxNodeTypeIds.INTERSECTION_TYPE,
        KotlinSyntaxNodeTypeIds.UNION_TYPE,
    )

    public val INSIDE_DIRECTIVE_EXPRESSIONS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxNodeTypeIds.REFERENCE_EXPRESSION,
        KotlinSyntaxNodeTypeIds.DOT_QUALIFIED_EXPRESSION,
    )

    /**
     * All the modifiers, i.e., the tokens that are parsed as elements of a modifier list.
     * The content is the same as in `KtTokens.MODIFIER_KEYWORDS_ARRAY`.
     */
    public val MODIFIERS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.PUBLIC_MODIFIER,
        KotlinSyntaxTokenIds.PROTECTED_MODIFIER,
        KotlinSyntaxTokenIds.PRIVATE_MODIFIER,
        KotlinSyntaxTokenIds.INTERNAL_MODIFIER,
        KotlinSyntaxTokenIds.EXPECT_MODIFIER,
        KotlinSyntaxTokenIds.ACTUAL_MODIFIER,
        KotlinSyntaxTokenIds.FINAL_MODIFIER,
        KotlinSyntaxTokenIds.OPEN_MODIFIER,
        KotlinSyntaxTokenIds.ABSTRACT_MODIFIER,
        KotlinSyntaxTokenIds.SEALED_MODIFIER,
        KotlinSyntaxTokenIds.CONST_MODIFIER,
        KotlinSyntaxTokenIds.EXTERNAL_MODIFIER,
        KotlinSyntaxTokenIds.OVERRIDE_MODIFIER,
        KotlinSyntaxTokenIds.LATEINIT_MODIFIER,
        KotlinSyntaxTokenIds.TAILREC_MODIFIER,
        KotlinSyntaxTokenIds.VARARG_MODIFIER,
        KotlinSyntaxTokenIds.SUSPEND_MODIFIER,
        KotlinSyntaxTokenIds.INNER_MODIFIER,
        KotlinSyntaxTokenIds.ENUM_MODIFIER,
        KotlinSyntaxTokenIds.ANNOTATION_MODIFIER,
        KotlinSyntaxTokenIds.FUN_MODIFIER,
        KotlinSyntaxTokenIds.COMPANION_MODIFIER,
        KotlinSyntaxTokenIds.INLINE_MODIFIER,
        KotlinSyntaxTokenIds.VALUE_MODIFIER,
        KotlinSyntaxTokenIds.INFIX_MODIFIER,
        KotlinSyntaxTokenIds.OPERATOR_MODIFIER,
        KotlinSyntaxTokenIds.DATA_MODIFIER,
        KotlinSyntaxTokenIds.ERROR_MODIFIER,
        KotlinSyntaxTokenIds.OUT_MODIFIER,
        KotlinSyntaxTokenIds.IN_MODIFIER,
        KotlinSyntaxTokenIds.REIFIED_MODIFIER,
        KotlinSyntaxTokenIds.NOINLINE_MODIFIER,
        KotlinSyntaxTokenIds.CROSSINLINE_MODIFIER,
    )

    public val VISIBILITY_MODIFIERS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.PRIVATE_MODIFIER,
        KotlinSyntaxTokenIds.PUBLIC_MODIFIER,
        KotlinSyntaxTokenIds.INTERNAL_MODIFIER,
        KotlinSyntaxTokenIds.PROTECTED_MODIFIER,
    )

    public val MODALITY_MODIFIERS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.ABSTRACT_MODIFIER,
        KotlinSyntaxTokenIds.FINAL_MODIFIER,
        KotlinSyntaxTokenIds.SEALED_MODIFIER,
        KotlinSyntaxTokenIds.OPEN_MODIFIER,
    )

    public val VAL_VAR: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.VAL_KEYWORD,
        KotlinSyntaxTokenIds.VAR_KEYWORD,
    )

    public val AUGMENTED_ASSIGNMENTS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.PLUSEQ,
        KotlinSyntaxTokenIds.MINUSEQ,
        KotlinSyntaxTokenIds.MULTEQ,
        KotlinSyntaxTokenIds.PERCEQ,
        KotlinSyntaxTokenIds.DIVEQ,
    )

    public val ALL_ASSIGNMENTS: SyntaxIdSet = AUGMENTED_ASSIGNMENTS + SyntaxIdSet.of(KotlinSyntaxTokenIds.EQ)

    public val QUALIFIED_ACCESS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxNodeTypeIds.DOT_QUALIFIED_EXPRESSION,
        KotlinSyntaxNodeTypeIds.SAFE_ACCESS_EXPRESSION,
        KotlinSyntaxNodeTypeIds.ERROR_SAFE_ACCESS_EXPRESSION,
    )

    public val ALL_SAFE_ACCESSES: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.SAFE_ACCESS,
        KotlinSyntaxTokenIds.ERROR_SAFE_ACCESS,
    )

    public val WHITESPACES: SyntaxIdSet = SyntaxIdSet.of(BasicSyntaxElementTypeIds.WHITE_SPACE)

    /**
     * The tokens inside a KDoc (`KDocSyntaxTokenIds`) are not comments, only the whole [KotlinSyntaxTokenIds.DOC_COMMENT] is,
     * see `KtTokens.COMMENTS`.
     */
    public val COMMENTS: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxTokenIds.EOL_COMMENT,
        KotlinSyntaxTokenIds.BLOCK_COMMENT,
        KotlinSyntaxTokenIds.DOC_COMMENT,
        KotlinSyntaxTokenIds.SHEBANG_COMMENT,
    )

    public val WHITE_SPACE_OR_COMMENT_BIT_SET: SyntaxIdSet = COMMENTS + WHITESPACES
}
