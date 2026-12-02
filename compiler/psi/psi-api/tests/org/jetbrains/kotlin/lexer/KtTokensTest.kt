/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lexer

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class KtTokensTest {
    /**
     * The PSI parser takes modifiers only from [KtTokens.MODIFIER_KEYWORDS_ARRAY], and the modifier list stubs can't store other tokens.
     */
    @Test
    fun modifierKeywordTokensAreInModifierKeywordsArray() {
        val missingTokens = KtTokens::class.java.fields
            .mapNotNull { it.get(null) as? KtModifierKeywordToken }
            .filter { it !in KtTokens.MODIFIER_KEYWORDS_ARRAY }

        // KT-92258: should be empty
        assertEquals(listOf(KtTokens.CONTRACT_KEYWORD), missingTokens)
    }
}
