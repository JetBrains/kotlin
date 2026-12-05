/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.isMarker
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.lexer.KtKeywordToken
import org.jetbrains.kotlin.lexer.KtModifierKeywordToken
import org.jetbrains.kotlin.lexer.KtSingleValueToken
import org.jetbrains.kotlin.lexer.KtToken
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.psiUtil.UNWRAPPABLE_TOKEN_TYPES
import org.jetbrains.kotlin.psi.stubs.elements.KtTokenSets
import org.junit.jupiter.api.Test
import java.lang.Deprecated
import java.lang.reflect.Modifier
import kotlin.reflect.KProperty
import kotlin.reflect.full.declaredMemberProperties
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(KtImplementationDetail::class)
@Suppress("UnstableApiUsage")
class PsiKmpSyntaxIdsConsistencyTest {
    /** The properties of [KotlinSyntaxElementTypes] holding element types (not their sets or maps). */
    private val kmpElementTypeProperties: List<KProperty<*>> = KotlinSyntaxElementTypes::class.members.filterIsInstance<KProperty<*>>()
        .filter { it.returnType.classifier == SyntaxElementType::class }

    @Test
    fun nodeTypes() {
        val psiFields = KtNodeTypes::class.java.declaredFields
        val kmpFields = kmpElementTypeProperties

        psiFields.forEach { psiField ->
            val psiNodeType = psiField.get(null) as IElementType
            val psiId = psiNodeType.syntaxId()
            if (psiField.isAnnotationPresent(Deprecated::class.java)) return@forEach

            val kmpField = kmpFields.find { it.name == psiField.name }
                ?: error("PSI_NODE_TYPE = $psiNodeType not found in KMP")

            val kmpNodeType = kmpField.getter.call(KotlinSyntaxElementTypes) as SyntaxElementType
            val kmpId = kmpNodeType.syntaxId

            assertEquals(
                psiId, kmpId,
                "KMP_ID = $kmpId KMP_NODE_TYPE = $kmpNodeType PSI_ID = $psiId PSI_NODE_TYPE = $psiNodeType"
            )
        }
    }

    @Test
    fun tokens() {
        val psiFields = KtTokens::class.java.declaredFields.filter { !it.type.isPrimitive }
        val kmpFields = kmpElementTypeProperties

        psiFields.forEach { psiField ->
            val psiNodeType = psiField.get(null) as? KtToken ?: return@forEach
            val psiId = psiNodeType.syntaxId()
            if (psiField.isAnnotationPresent(Deprecated::class.java)) return@forEach

            val kmpField = kmpFields.find { it.name == psiField.name || it.name.replace("_MODIFIER", "_KEYWORD") == psiField.name }
                ?: error("PSI_NODE_TYPE = $psiNodeType (${psiField.name}) not found in KMP")

            val kmpNodeType = kmpField.getter.call(KotlinSyntaxElementTypes) as SyntaxElementType
            val kmpId = kmpNodeType.syntaxId

            assertEquals(
                psiId, kmpId,
                "KMP_ID = $kmpId KMP_NODE_TYPE = $kmpNodeType PSI_ID = $psiId PSI_NODE_TYPE = $psiNodeType"
            )
        }
    }

    /**
     * [KotlinSyntaxElementTypes.MODIFIERS] must be the KMP counterpart of [KtTokens.MODIFIER_KEYWORDS_ARRAY]:
     * the PSI and KMP parsers use them to parse modifier lists, so the same tokens must get into the lists.
     *
     * A modifier list is then extracted from the PSI and LightTree parse trees by the class of the token ([KtModifierKeywordToken]),
     * and from the KMP parse tree by the set, so all the tokens of that class must be in the array.
     */
    @Test
    fun modifiers() {
        val psiModifiers = KtTokens.MODIFIER_KEYWORDS_ARRAY.associateBy { it.syntaxId() }
        val kmpModifiers = KotlinSyntaxElementTypes.MODIFIERS.associateBy { it.syntaxId }

        assertEquals(
            emptyMap(), psiModifiers - kmpModifiers.keys,
            "The tokens of `KtTokens.MODIFIER_KEYWORDS_ARRAY` that are not in `KotlinSyntaxElementTypes.MODIFIERS`"
        )
        assertEquals(
            emptyMap(), kmpModifiers - psiModifiers.keys,
            "The tokens of `KotlinSyntaxElementTypes.MODIFIERS` that are not in `KtTokens.MODIFIER_KEYWORDS_ARRAY`"
        )
        assertEquals(
            KotlinSyntaxIdSets.MODIFIERS.toSortedSet(), kmpModifiers.keys.toSortedSet(),
            "`KotlinSyntaxIdSets.MODIFIERS` and `KotlinSyntaxElementTypes.MODIFIERS` differ"
        )

        val modifierTokensOutOfArray = KtTokens::class.java.declaredFields
            .mapNotNull { it.get(null) as? KtModifierKeywordToken }
            .filter { it !in KtTokens.MODIFIER_KEYWORDS_ARRAY }
        assertEquals(
            emptyList(), modifierTokensOutOfArray,
            "`KtModifierKeywordToken`s that are not in `KtTokens.MODIFIER_KEYWORDS_ARRAY`"
        )
    }

    /**
     * Every element type registered in [KotlinSyntaxElementTypes] must be the same kind as its PSI counterpart:
     * either a token or a node type ([isMarker]).
     * PSI tokens are the element types declared in [KtTokens] and [TokenType.BAD_CHARACTER], and everything else is a node type.
     */
    @Test
    fun tokensAndNodeTypes() {
        val psiTokens = KtTokens::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
            .mapNotNull { it.get(null) as? IElementType }
            .toSet() + TokenType.BAD_CHARACTER // The platform token that is not redeclared in `KtTokens` (unlike `WHITE_SPACE`)

        // KDoc element types are not yet mapped by `syntaxId()`, so their kind is taken from the holder of the ID
        val kdocTokenIds = KDocSyntaxTokenIds::class.java.intConstants()
        val kdocNodeTypeIds = KDocSyntaxNodeTypeIds::class.java.intConstants()

        var checkedCount = 0
        for (id in BasicSyntaxElementTypeIds.NO_ID + 1..<SYNTAX_ELEMENT_TYPES_COUNT) {
            val kmpElementType = KotlinSyntaxElementTypes.getElementType(id) ?: continue
            val psiElementType = id.elementType()
            val isTokenExpected = when {
                psiElementType != null -> psiElementType in psiTokens
                id in kdocTokenIds -> true
                id in kdocNodeTypeIds -> false
                else -> error("KMP_ELEMENT_TYPE = $kmpElementType with ID = $id has neither a PSI counterpart nor a KDoc ID")
            }

            assertEquals(
                !isTokenExpected, kmpElementType.isMarker(),
                "Is it a node type? KMP_ID = $id KMP_ELEMENT_TYPE = $kmpElementType PSI_ELEMENT_TYPE = $psiElementType"
            )
            checkedCount++
        }

        assertEquals(kmpElementTypeProperties.size, checkedCount, "Not all element types declared in `KotlinSyntaxElementTypes` are registered")
    }

    /**
     * [KotlinSyntaxElementTypes.SINGLE_VALUE_TOKENS] must be the KMP counterpart of the [KtSingleValueToken] class:
     * a KMP token is in the set if and only if its PSI counterpart is an instance of the class.
     */
    @Test
    fun singleValueTokens() {
        assertEquals(
            emptyList(), KotlinSyntaxElementTypes.SINGLE_VALUE_TOKENS.filter { it.isMarker() },
            "The element types of `KotlinSyntaxElementTypes.SINGLE_VALUE_TOKENS` that are node types"
        )

        // KDoc element types are not yet mapped by `syntaxId()`, but there are no single value tokens among them
        val kdocSingleValueTokens = KotlinSyntaxElementTypes.SINGLE_VALUE_TOKENS.filter { it.syntaxId.elementType() == null }
        assertEquals(emptyList(), kdocSingleValueTokens, "The single value tokens without PSI counterparts")

        for (id in BasicSyntaxElementTypeIds.NO_ID + 1..<SYNTAX_ELEMENT_TYPES_COUNT) {
            val kmpToken = KotlinSyntaxElementTypes.getElementType(id) ?: continue
            val psiToken = id.elementType() ?: continue
            assertEquals(
                psiToken is KtSingleValueToken, kmpToken in KotlinSyntaxElementTypes.SINGLE_VALUE_TOKENS,
                "Is it a single value token? KMP_ID = $id KMP_TOKEN = $kmpToken PSI_TOKEN = $psiToken (${psiToken::class.simpleName})"
            )
        }
    }

    private fun Class<*>.intConstants(): Set<Int> = declaredFields
        .filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
        .mapTo(mutableSetOf()) { it.getInt(null) }

    @Test
    fun basicElementTypes() {
        listOf(
            TokenType.WHITE_SPACE to SyntaxTokenTypes.WHITE_SPACE,
            TokenType.BAD_CHARACTER to SyntaxTokenTypes.BAD_CHARACTER,
            TokenType.ERROR_ELEMENT to SyntaxTokenTypes.ERROR_ELEMENT,
        ).forEach { [psiElementType, kmpElementType] ->
            val psiId = psiElementType.syntaxId()
            val kmpId = kmpElementType.syntaxId

            assertNotEquals(BasicSyntaxElementTypeIds.NO_ID, psiId, "PSI_ELEMENT_TYPE = $psiElementType has no ID")
            assertEquals(
                psiId, kmpId,
                "KMP_ID = $kmpId KMP_ELEMENT_TYPE = $kmpElementType PSI_ID = $psiId PSI_ELEMENT_TYPE = $psiElementType"
            )
        }
    }

    @Test
    fun syntaxIdSets() {
        val psiSets = mapOf(
            KotlinSyntaxIdSets::UNWRAPPABLE_TOKEN_TYPES.name to UNWRAPPABLE_TOKEN_TYPES,
            KotlinSyntaxIdSets::TYPE_ELEMENT_TYPES.name to KtTokenSets.TYPE_ELEMENT_TYPES,
            KotlinSyntaxIdSets::INSIDE_DIRECTIVE_EXPRESSIONS.name to KtTokenSets.INSIDE_DIRECTIVE_EXPRESSIONS,
            KotlinSyntaxIdSets::MODIFIERS.name to KtTokens.MODIFIER_KEYWORDS,
            KotlinSyntaxIdSets::VISIBILITY_MODIFIERS.name to KtTokens.VISIBILITY_MODIFIERS,
            KotlinSyntaxIdSets::MODALITY_MODIFIERS.name to KtTokens.MODALITY_MODIFIERS,
            KotlinSyntaxIdSets::VAL_VAR.name to KtTokens.VAL_VAR,
            KotlinSyntaxIdSets::AUGMENTED_ASSIGNMENTS.name to KtTokens.AUGMENTED_ASSIGNMENTS,
            KotlinSyntaxIdSets::ALL_ASSIGNMENTS.name to KtTokens.ALL_ASSIGNMENTS,
            KotlinSyntaxIdSets::QUALIFIED_ACCESS.name to KtTokens.QUALIFIED_ACCESS,
            KotlinSyntaxIdSets::ALL_SAFE_ACCESSES.name to KtTokens.ALL_SAFE_ACCESSES,
            KotlinSyntaxIdSets::WHITESPACES.name to KtTokens.WHITESPACES,
            KotlinSyntaxIdSets::COMMENTS.name to KtTokens.COMMENTS,
            KotlinSyntaxIdSets::WHITE_SPACE_OR_COMMENT_BIT_SET.name to KtTokens.WHITE_SPACE_OR_COMMENT_BIT_SET,
        )

        for (idSetProperty in KotlinSyntaxIdSets::class.declaredMemberProperties) {
            val name = idSetProperty.name
            val psiSet = assertNotNull(psiSets[name], "$name: no PSI counterpart is specified")
            val idSet = idSetProperty.get(KotlinSyntaxIdSets) as SyntaxIdSet
            val psiIds = psiSet.types.map { it.syntaxId() }
            assertEquals(psiIds.toSortedSet(), idSet.toSortedSet(), "$name: KotlinSyntaxIdSets and PSI sets differ")
        }
    }

    /**
     * The rule that a literal may not be glued to a keyword is declared separately for PSI/LightTree (`KtLiteralPrefixAndSuffix`,
     * any [KtKeywordToken]) and for the KMP parse tree ([KotlinSyntaxElementTypes.KEYWORDS_AND_MODIFIERS]),
     * so the two must match.
     */
    @Test
    fun keywordsAndModifiers() {
        val psiKeywordIds = KtTokens::class.java.declaredFields.mapNotNull { (it.get(null) as? KtKeywordToken)?.syntaxId() }
        val kmpKeywordIds = KotlinSyntaxElementTypes.KEYWORDS_AND_MODIFIERS.map { it.syntaxId }
        assertEquals(psiKeywordIds.toSortedSet(), kmpKeywordIds.toSortedSet(), "PSI and KMP keywords differ")
    }

    @Test
    fun elementTypeIsInverseOfSyntaxId() {
        assertNull(BasicSyntaxElementTypeIds.NO_ID.elementType())

        // KDoc element types are not yet mapped by `syntaxId()`
        for (holder in listOf(BasicSyntaxElementTypeIds::class, KotlinSyntaxTokenIds::class, KotlinSyntaxNodeTypeIds::class)) {
            val fields = holder.java.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
            for (field in fields) {
                val id = field.getInt(null)
                if (id == BasicSyntaxElementTypeIds.NO_ID) continue
                val elementType = assertNotNull(id.elementType(), "No element type for ${holder.simpleName}.${field.name} = $id")
                assertEquals(id, elementType.syntaxId(), "${holder.simpleName}.${field.name} is mapped to $elementType with another ID")
            }
        }
    }

    /**
     * The PSI and KMP element types with the same ID must have the same names, since the names get into parse tree dumps
     * and diagnostic messages (e.g., the name of a keyword).
     */
    @Test
    fun elementTypeNames() {
        // KDoc element types are not yet mapped by `syntaxId()`
        for (holder in listOf(BasicSyntaxElementTypeIds::class, KotlinSyntaxTokenIds::class, KotlinSyntaxNodeTypeIds::class)) {
            val fields = holder.java.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
            for (field in fields) {
                val id = field.getInt(null)
                if (id == BasicSyntaxElementTypeIds.NO_ID) continue
                val name = "${holder.simpleName}.${field.name}"
                val psiElementType = assertNotNull(id.elementType(), "No PSI element type for $name = $id")
                val kmpElementType = assertNotNull(KotlinSyntaxElementTypes.getElementType(id), "No KMP element type for $name = $id")
                assertEquals(
                    psiElementType.toString(),
                    kmpElementType.toString(),
                    "$name: the names of the PSI and KMP element types differ"
                )
            }
        }
    }
}
