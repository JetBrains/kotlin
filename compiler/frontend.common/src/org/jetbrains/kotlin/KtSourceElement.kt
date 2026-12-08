/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin

import org.jetbrains.kotlin.diagnostics.TextRange
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.syntax.BasicSyntaxElementTypeIds
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.util.OperatorNameConventions

sealed class AbstractKtSourceElement {
    abstract val startOffset: Int
    abstract val endOffset: Int
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AbstractKtSourceElement) return false

        if (startOffset != other.startOffset) return false
        if (endOffset != other.endOffset) return false

        return true
    }

    override fun hashCode(): Int {
        var result = startOffset
        result = 31 * result + endOffset
        return result
    }
}

class KtOffsetsOnlySourceElement(
    override val startOffset: Int,
    override val endOffset: Int,
) : AbstractKtSourceElement()

object KtMissingSourceElement : AbstractKtSourceElement() {
    override val startOffset: Int
        get() = TextRange.IMPROPER_RANGE.startOffset
    override val endOffset: Int
        get() = TextRange.IMPROPER_RANGE.endOffset
}

/**
 * [KtSourceElement] represents the AST element associated with a specific location in the source code. It allows the compiler to map back
 * to the source file.
 *
 * A source element can be either real or fake:
 *
 * - Real source elements are backed directly by a corresponding AST element (see [KtRealSourceElementKind]).
 * - Fake source elements are a combination of a real AST element and a [fake source element kind][KtFakeSourceElementKind].
 *
 * The two current implementations of [KtSourceElement] cover light tree (`KtLightSourceElement`) and PSI (`KtPsiSourceElement`) source
 * elements. They are declared in `compiler:frontend.common-psi`, so this module doesn't depend on a concrete parse tree.
 *
 * ### Distinct source elements
 *
 * **Constraint:** Each FIR declaration should have a distinct `(realSource, sourceElementKind)` pair as its source element. This includes
 * local declarations. Source-based symbol IDs (see `FirSymbolId`) are based on the source element, so the constraint ensures that they
 * identify their declarations unambiguously.
 *
 * This constraint can be checked per file because source elements from different files can never be equal, as real source nodes are
 * distinct between files.
 *
 * When the constraint is violated, we can have two different FIR declarations with the same source element. Their source-based symbol IDs
 * would then be equal, so the declarations couldn't be told apart as cache keys or references.
 *
 * This constraint does not (yet) apply to non-declaration FIR elements, so, for example, it is currently legal for multiple FIR expressions
 * to share the same source element.
 *
 * #### Compiler plugin-generated declarations
 *
 * Compiler plugin-generated FIR declarations are exempt from the distinctness constraint. We cannot rely on third-party compiler plugins to
 * test for distinct source elements, nor for them to have exhaustive test data. Nor is it good to place such a burden on compiler plugin
 * developers, who may not have an intricate knowledge of FIR internals.
 *
 * Due to this exemption, plugin-generated declarations have unique symbol IDs, so FIR file/declaration caches must not discard them. This
 * is currently satisfied as follows:
 *
 * - `FirExtensionDeclarationsSymbolProvider` stores plugin-generated FIR declarations for the lifetime of its session.
 * - Additionally, in compiler mode, plugin-generated FIR declarations are materialized into new FIR files, but all symbol IDs are unique
 *   and no cache discards FIR declarations.
 * - In Analysis API mode, plugin-generated FIR declarations are only materialized for FIR dump checking in tests. Hence, plugin-generated
 *   declarations are not cached outside `FirExtensionDeclarationsSymbolProvider`.
 *
 * Local declarations generated into *existing* FIR files with `FirFunctionCallRefinementExtension` are an exception to this rule. Compiler
 * plugins must provide distinct source elements in this case, as we generally need all declarations in a source FIR file to have distinct
 * source elements. See the KDoc of `FirFunctionCallRefinementExtension` for more information.
 */
// TODO: consider renaming to something like AstBasedSourceElement
abstract class KtSourceElement : AbstractKtSourceElement() {
    /**
     * The syntax ID of the underlying AST node, or [BasicSyntaxElementTypeIds.NO_ID] if there's no AST node.
     * Non-nullable to avoid boxing on hot paths that compare it with constants.
     */
    abstract val syntaxId: SyntaxId
    abstract val kind: KtSourceElementKind

    abstract fun getElementTextInContextForDebug(): String

    /** Implementation must compute the hashcode from the source element. */
    abstract override fun hashCode(): Int

    /** Elements of the same source should be considered equal. */
    abstract override fun equals(other: Any?): Boolean

    abstract fun fakeElement(
        newKind: KtFakeSourceElementKind,
        offsetStrategy: KtSourceElementOffsetStrategy = KtSourceElementOffsetStrategy.Default,
    ): KtSourceElement

    abstract fun realElement(): KtSourceElement

    abstract val text: CharSequence
}

/**
 * Checking for `KtFakePsiSourceElement` only works for PSI sources.
 *
 * To check for a fake source regardless of source type, check if [KtSourceElement.kind] is a [KtFakeSourceElementKind].
 */
@RequiresOptIn
annotation class SuspiciousFakeSourceCheck

val KtSourceElement?.text: CharSequence?
    get() = this?.text

fun sourceKindForIncOrDec(operation: Name, isPrefix: Boolean) = when (operation) {
    OperatorNameConventions.INC -> if (isPrefix) {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PrefixInc()
    } else {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PostfixInc()
    }
    OperatorNameConventions.DEC -> if (isPrefix) {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PrefixDec()
    } else {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PostfixDec()
    }
    else -> error("Unexpected operator: ${operation.identifier}")
}
