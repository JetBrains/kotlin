/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceElementKind
import org.jetbrains.kotlin.PsiSpecificApi
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.butIf
import org.jetbrains.kotlin.utils.addToStdlib.popLast
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

/**
 * Unlike `(SyntaxId) -> Boolean`, [matches] takes a primitive `Int`, so non-inline functions can call it for every visited node
 * without boxing the IDs (some of them are out of the `Integer` cache range).
 */
fun interface SyntaxIdPredicate {
    fun matches(id: SyntaxId): Boolean
}

/**
 * Receives the modifier keywords of an element, see [SyntaxService.forEachExplicitModifier].
 *
 * Unlike `(SyntaxId, T) -> Boolean`, [process] takes the ID of the modifier as a primitive `Int`, so the ID isn't boxed.
 */
fun interface SourceModifierProcessor<in T : KtSourceElement> {
    /**
     * @param tokenId The ID of the modifier keyword (one of the `*_MODIFIER` IDs from [KotlinSyntaxTokenIds]).
     * @return `true` to continue the iteration or `false` to stop it.
     */
    fun process(tokenId: SyntaxId, source: T): Boolean
}

/**
 * The operations on source elements that have to look into their parse tree.
 * Each parse tree (PSI, LightTree, KMP) has its own implementation, which is provided by [ParseTreeKind.syntaxService].
 *
 * The source elements returned by the operations are specific to the parse tree ([T]), but the receivers are not,
 * so the code that uses the service doesn't depend on the parse tree. Every implementation checks with [unwrap]
 * that the passed element is based on its parse tree.
 */
abstract class SyntaxService<T : KtSourceElement> {
    abstract fun KtSourceElement.unwrap(): T

    protected fun unwrapError(actualSourceElement: KtSourceElement): Nothing {
        errorWithAttachment(
            "${this::class.simpleName} can't process ${actualSourceElement::class.simpleName}. " +
                    "The parse tree kind of the compilation must match the one of its sources."
        ) {
            withEntry("source", actualSourceElement) { it.getElementTextInContextForDebug() }
            withEntry("sourceKind", actualSourceElement.kind::class.simpleName)
        }
    }

    /**
     * The name of the node type or token with this [SyntaxId], e.g., `private` or `class`.
     * It's used, for instance, to render modifiers in diagnostics.
     *
     * TODO: KT-91973
     */
    abstract val SyntaxId.name: String

    /**
     * Iterates recursively over the descendants of the element in pre-order, up to the given [depth] or indefinitely if [depth] is -1.
     * The element itself is not visited. With [reverse], the children of each node are visited from last to first.
     *
     * [processChild] is invoked for each descendant whose type satisfies [isTargetType].
     * It returns `true` to continue the iteration or `false` to stop it.
     */
    abstract fun KtSourceElement.forEachChildMatching(
        depth: Int,
        reverse: Boolean,
        isTargetType: SyntaxIdPredicate,
        processChild: (T) -> Boolean,
    )

    /**
     * The tree-independent part of [forEachChildMatching].
     */
    protected inline fun <N> forEachChildMatching(
        root: N,
        depth: Int,
        reverse: Boolean,
        isTargetType: SyntaxIdPredicate,
        getSyntaxId: (N) -> SyntaxId,
        getChildren: (N) -> List<N>,
        processChild: (N) -> Boolean,
    ) {
        val stack = mutableListOf(root to 0)

        while (stack.isNotEmpty()) {
            val [element, currentDepth] = stack.popLast()

            if (currentDepth != 0 && isTargetType.matches(getSyntaxId(element)) && !processChild(element)) {
                return
            }

            if (currentDepth == depth) {
                continue
            }

            getChildren(element).butIf(!reverse) { it.asReversed() }.forEach { child ->
                stack += child to (currentDepth + 1)
            }
        }
    }

    /**
     * Returns the modifier keywords and the annotation entries of the element, or `null` if it has no modifier list.
     *
     * It creates the source elements of all the modifiers and annotations.
     * Prefer [hasExplicitModifier], [hasExplicitModifierMatching], [findExplicitModifierSource] and [forEachExplicitModifier],
     * which create only the requested ones.
     */
    abstract fun KtSourceElement.extractModifierList(): SourceModifierList?

    /**
     * Returns whether the element has the modifier keyword with the given [tokenId]. No source elements are created.
     */
    abstract fun KtSourceElement.hasExplicitModifier(tokenId: SyntaxId): Boolean

    /**
     * Returns whether the element has a modifier keyword whose ID satisfies [isTargetModifier]. No source elements are created.
     */
    abstract fun KtSourceElement.hasExplicitModifierMatching(isTargetModifier: SyntaxIdPredicate): Boolean

    /**
     * Returns the source of the first modifier keyword with the given [tokenId], or `null` if the element doesn't have it.
     */
    abstract fun KtSourceElement.findExplicitModifierSource(tokenId: SyntaxId): T?

    /**
     * Iterates over the modifier keywords of the element in source order until [process] returns `false`.
     */
    abstract fun KtSourceElement.forEachExplicitModifier(process: SourceModifierProcessor<T>)

    abstract fun KtSourceElement.findContextParameterListSources(): List<T>

    abstract fun KtSourceElement.findFunctionTypeContextParameterListSource(): T?

    abstract fun KtSourceElement.findDefaultValueSource(): T?

    /**
     * Finds the `val` or `var` keyword among the direct children of the element
     * (e.g., of a parameter, a property, a destructuring declaration or its entry).
     */
    abstract fun KtSourceElement.findValOrVarKeywordSource(): T?

    abstract fun KtSourceElement.findExplicitReceiverOfDotQualifiedSource(): T?

    /**
     * Returns the selector of a qualified expression (`b` in `a.b` or `a?.b`), or `null` if it's missing.
     * This should only be called for a source element corresponding to a qualified expression.
     */
    abstract fun KtSourceElement.findSelectorOfQualifiedSource(): T?

    /**
     * Returns the parent of the element in the syntax tree as a source element of the given [newKind], or `null` if it's the root.
     */
    abstract fun KtSourceElement.findParentSource(newKind: KtSourceElementKind): T?

    /**
     * Returns the operation reference of an operation expression (`+` in `a + b`, `!` in `!a`, `as` in `a as T`, `is` in `a is T`)
     * as a source element of the given [newKind], or `null` if the element is not an operation expression.
     */
    abstract fun KtSourceElement.findOperationReferenceSource(newKind: KtSourceElementKind): T?

    /**
     * Returns whether the operand of this assignment is parenthesized, labeled or annotated.
     *
     * The operand is the left-hand side of an assignment or augmented-assignment operator call (`(x) = ...`, `(x) += ...`), the base of a
     * postfix increment or decrement (`(x)++`), or the operand of a prefix increment or decrement (`++(x)`).
     * This should only be called for a source element corresponding to one of those constructs.
     */
    abstract fun KtSourceElement.hasUnwrappableAsAssignmentLhs(): Boolean

    abstract fun KtSourceElement.findParameterNameSource(name: Name): T?

    abstract fun KtSourceElement.getContainingStringTemplateEntriesCount(): Int?

    abstract fun KtSourceElement.isTrailingLambdaOnNewLine(): Boolean

    /**
     * Returns whether this type reference is the callee of a constructor call,
     * i.e., a supertype is initialized by calling its constructor: `class A : B()`
     *
     * Returns `false` for a supertype without a constructor call (`class A : I`) and for an element that isn't a type reference.
     */
    abstract fun KtSourceElement.isInConstructorCallee(): Boolean

    /**
     * Returns whether this type reference is declared in a `where` clause rather than in the type parameter declaration itself.
     */
    abstract fun KtSourceElement.isInTypeConstraint(): Boolean

    /**
     * Returns the identifier of a reference, a type projection, or the selector of a qualified expression as written in the source
     * (e.g., `_` or `__`), or `null` if it's not applicable to the element.
     */
    abstract fun KtSourceElement.getRawIdentifier(): CharSequence?

    /**
     * Returns the name identifier of this declaration (if applicable) as written in the source.
     */
    abstract fun KtSourceElement.getRawName(): String?

    /**
     * Returns whether this type reference is nullable twice in the source (e.g., `String??`).
     */
    abstract fun KtSourceElement.isRedundantNullable(): Boolean

    /**
     * Returns whether this enum entry has a body in source.
     *
     * Returns `false` if entry has a constructor call, but doesn't have a body:
     *
     * ```kotlin
     * enum class E(i: Int) { FOO(42) }
     * ```
     *
     * We have to go down to source level, since this cannot be checked only by FIR element. This is because in FIR all enum entries
     * with constructor calls have a fake `FirEnumEntry.initializer` with an anonymous object,
     * regardless of whether the entry had body originally.
     */
    abstract fun KtSourceElement.hasEnumEntryBody(): Boolean

    /**
     * Returns whether this enum entry has an initializer (a constructor call) in source.
     *
     * Reason of implementing this at source level and not in FIR is same as in [hasEnumEntryBody] method.
     */
    abstract fun KtSourceElement.hasEnumEntryInitializer(): Boolean

    /**
     * Whether the element is a binary expression with an annotated leftmost operand that is placed directly in a statement container,
     * possibly as the leftmost operand of an enclosing chain of binary expressions.
     *
     * The annotation applies only to the leftmost operand, not to the whole expression, as one might expect:
     *
     * ```kotlin
     * fun foo(x: Int, y: Int) {
     *     @Ann x + y * 2 > 0 // `true` for `@Ann x + y * 2`, the leftmost operand of `> 0`
     *     1 + @Ann x         // `false`: the annotated operand is not the leftmost one
     *     val z = @Ann x + y // `false`: not a statement
     * }
     * ```
     */
    abstract fun KtSourceElement.isAnnotatedBinaryExpressionStatement(): Boolean

    /**
     * Finds the delegated super type entry (`Foo by bar`) that directly contains the element.
     */
    abstract fun KtSourceElement.findDelegatedSuperTypeEntrySource(): T?

    /**
     * Invokes [process] for each `is` or binary expression that is the condition expression or the range of a `when` branch.
     * The receiver is a `when` expression with a subject, and [process] gets the condition expression and its operation,
     * which is either [KotlinSyntaxNodeTypeIds.IS_EXPRESSION] or the ID of the operator token of the binary
     * expression.
     *
     * Parenthesized conditions are skipped:
     *
     * ```kotlin
     * when (x) {
     *     a < b -> {}       // `a < b` with `LT`
     *     in a..b -> {}     // `a..b` with `RANGE`
     *     y is String -> {} // `y is String` with `IS_EXPRESSION`
     *     (a < b) -> {}     // skipped
     * }
     * ```
     */
    abstract fun KtSourceElement.forEachWhenConditionOperation(process: (expression: T, operation: SyntaxId) -> Unit)

    /**
     * Returns whether the element is a direct child of a `for` loop (e.g., the loop parameter).
     */
    abstract fun KtSourceElement.isChildOfForLoop(): Boolean

    /**
     * Returns the start offset of the element, skipping its leading comments (e.g., KDoc) and the whitespace after them.
     */
    abstract fun KtSourceElement.getStartOffsetSkippingComments(): Int

    /**
     * Finds the annotations on [typeArgument] of the call if it's an underscore type argument (`_`).
     * Here, the receiver is the call.
     */
    abstract fun KtSourceElement.findUnderscoreTypeArgumentAnnotationSources(typeArgument: KtSourceElement): List<T>

    /**
     * Finds the token glued to the start of the literal if the element is a literal and such a token is prohibited, as in `a foo"bar"`.
     * See `org.jetbrains.kotlin.KtLiteralPrefixAndSuffix`.
     *
     * The implementations for the trees whose parser already reports the problem return `null` (LightTree, KMP)
     */
    abstract fun KtSourceElement.findProhibitedLiteralPrefixSource(): T?

    /**
     * Finds the token glued to the end of the literal if the element is a literal and such a token is prohibited, as in `1in a`.
     * See [findProhibitedLiteralPrefixSource].
     */
    abstract fun KtSourceElement.findProhibitedLiteralSuffixSource(): T?

    /**
     * Returns whether the element belongs to the file with the [fileSource] source.
     * Both the element and [fileSource] must be based on the parse tree of this service.
     */
    abstract fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean

    /**
     * Returns whether the element comes from Kotlin source code, i.e., the other operations of this service can process it.
     * Returns `false` for Java sources and for compiled (including stub-based) declarations.
     *
     * Unlike the other operations, it accepts elements that are based on any parse tree:
     * the tree of Java sources doesn't depend on the tree that is used for Kotlin sources.
     */
    abstract fun KtSourceElement.isKotlinSource(): Boolean

    /**
     * The path of the PSI file that contains the element, or `null` if the element isn't based on PSI.
     */
    @PsiSpecificApi
    open val KtSourceElement.psiContainingFilePath: String?
        get() = null
}
