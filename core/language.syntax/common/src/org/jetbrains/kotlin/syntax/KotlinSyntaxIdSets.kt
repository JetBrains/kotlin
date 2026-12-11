/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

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
 * - `KotlinSyntaxElementTypes`, which declares the sets that are used by the KMP parser itself besides the syntax services.
 * - This object.
 * - Their own `SyntaxElementTypeSet`. A set isn't added here just for the LightTree and KMP implementations of the same
 *   functionality: the LightTree implementation uses the PSI token set and is going to be removed eventually.
 */
public object KotlinSyntaxIdSets {
    public val UNWRAPPABLE_TOKEN_TYPES: SyntaxIdSet = SyntaxIdSet.of(
        KotlinSyntaxNodeTypeIds.PARENTHESIZED,
        KotlinSyntaxNodeTypeIds.LABELED_EXPRESSION,
        KotlinSyntaxNodeTypeIds.ANNOTATED_EXPRESSION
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

    public val WHITE_SPACE_OR_COMMENT_BIT_SET: SyntaxIdSet = SyntaxIdSet.of(
        BasicSyntaxElementTypeIds.WHITE_SPACE,
        KotlinSyntaxTokenIds.EOL_COMMENT,
        KotlinSyntaxTokenIds.BLOCK_COMMENT,
        KotlinSyntaxTokenIds.DOC_COMMENT,
        KotlinSyntaxTokenIds.SHEBANG_COMMENT,
    )
}
