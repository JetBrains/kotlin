/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import com.intellij.openapi.util.TextRange
import com.intellij.psi.SmartPsiElementPointer
import org.jetbrains.kotlin.analysis.api.KaIdeApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.ShortenStrategy.Companion.defaultCallableShortenStrategy
import org.jetbrains.kotlin.analysis.api.components.ShortenStrategy.Companion.defaultClassShortenStrategy
import org.jetbrains.kotlin.analysis.api.internals.internals
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaEnumEntrySymbol
import org.jetbrains.kotlin.kdoc.psi.impl.KDocName
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.*

/**
 * The session component which [collects][collectPossibleReferenceShortenings] the references of a file
 * that can be shortened, if necessary by adding imports.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaIdeApi
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaReferenceShortener : KaLifetimeOwner {
    /**
     * Collects possible references to shorten.
     *
     * See [defaultClassShortenStrategy] and [defaultCallableShortenStrategy]
     * for the default shortening logic.
     *
     * Also see `org.jetbrains.kotlin.idea.base.analysis.api.utils.shortenReferences` and functions around it.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.components.collectPossibleReferenceShortenings' from the context-parameter" +
                " API instead.",
        replaceWith = ReplaceWith(
            expression = "collectPossibleReferenceShortenings(file, selection, shortenOptions, classShortenStrategy, " +
                    "callableShortenStrategy)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.components.collectPossibleReferenceShortenings",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaIdeApi
    public fun collectPossibleReferenceShortenings(
        file: KtFile,
        selection: TextRange = file.textRange,
        shortenOptions: ShortenOptions = ShortenOptions.DEFAULT,
        classShortenStrategy: (KaClassLikeSymbol) -> ShortenStrategy = defaultClassShortenStrategy,
        callableShortenStrategy: (KaCallableSymbol) -> ShortenStrategy = defaultCallableShortenStrategy
    ): ShortenCommand

    /**
     * Collects possible references to shorten in [element]s text range.
     *
     * See [defaultClassShortenStrategy] and [defaultCallableShortenStrategy]
     * for the default shortening logic.
     *
     * Also see `org.jetbrains.kotlin.idea.base.analysis.api.utils.shortenReferences` and functions around it.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.components.collectPossibleReferenceShorteningsInElement' from the" +
                " context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "collectPossibleReferenceShorteningsInElement(element, shortenOptions, classShortenStrategy, " +
                    "callableShortenStrategy)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.components.collectPossibleReferenceShorteningsInElement",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaIdeApi
    public fun collectPossibleReferenceShorteningsInElement(
        element: KtElement,
        shortenOptions: ShortenOptions = ShortenOptions.DEFAULT,
        classShortenStrategy: (KaClassLikeSymbol) -> ShortenStrategy = defaultClassShortenStrategy,
        callableShortenStrategy: (KaCallableSymbol) -> ShortenStrategy = defaultCallableShortenStrategy
    ): ShortenCommand
}

/**
 * Options which enable additional kinds of shortening
 * in [collectPossibleReferenceShortenings][KaReferenceShortener.collectPossibleReferenceShortenings],
 * such as the removal of redundant `this` qualifiers.
 * All of them are disabled in [DEFAULT] and enabled in [ALL_ENABLED].
 *
 * @property removeThis If set to `true`, reference shortener will detect redundant `this` qualifiers
 * and will collect them to [ShortenCommand.listOfQualifierToShortenInfo].
 *
 * @property removeThisLabels If set to `true`, reference shortener will detect redundant labels on `this` expressions,
 * and will collect them to [ShortenCommand.thisLabelsToShorten]
 *
 * @property removeContextSensitiveResolutionQualifiers If set to `true`, the reference shortener will detect removable qualifiers
 * on references that rely on context-sensitive resolution (e.g., enum entries and sealed class subobjects that can be resolved
 * without an explicit qualifier when the expected type is known from context).
 *
 * This applies only when the corresponding [ShortenStrategy] is [ShortenStrategy.SHORTEN_IF_ALREADY_IMPORTED] or higher.
 *
 * See [org.jetbrains.kotlin.config.LanguageFeature.ContextSensitiveResolutionUsingExpectedType].
 *
 * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
 */
@KaIdeApi
public data class ShortenOptions(
    public val removeThis: Boolean = false,
    public val removeThisLabels: Boolean = false,
    public val removeContextSensitiveResolutionQualifiers: Boolean = false,
) {
    @KaIdeApi
    public companion object {
        public val DEFAULT: ShortenOptions = ShortenOptions()

        public val ALL_ENABLED: ShortenOptions = ShortenOptions(
            removeThis = true,
            removeThisLabels = true,
            removeContextSensitiveResolutionQualifiers = true,
        )
    }
}

/**
 * How a reference should be shortened: not at all, only if its target is already imported, or by adding an import or a star import.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
public enum class ShortenStrategy {
    /** Skip shortening references to this symbol. */
    DO_NOT_SHORTEN,

    /**
     * Only shorten references to this symbol if it's possible without adding a new import directive to the file. Otherwise, leave it as
     * it is.
     *
     * Example:
     *   package a.b.c
     *   import foo.bar
     *   fun test() {}
     *   fun runFunctions() {
     *     foo.bar()     // -> bar()
     *     a.b.c.test()  // -> test()
     *   }
     */
    SHORTEN_IF_ALREADY_IMPORTED,

    /**
     * Shorten references to this symbol and import it into the file if importing it is needed for the shortening.
     *
     * Example:
     *   package a.b.c
     *   fun test() {}
     *   fun runFunctions() {
     *     foo.bar()     // -> bar() and add a new import directive `import foo.bar`
     *     a.b.c.test()  // -> test()
     *   }
     */
    SHORTEN_AND_IMPORT,

    /**
     * Shorten references to this symbol and import this symbol and all its sibling symbols with star import on the parent if importing them
     * is needed for the shortening.
     */
    SHORTEN_AND_STAR_IMPORT;

    @KaIdeApi
    public companion object {
        @KaIdeApi
        public val defaultClassShortenStrategy: (KaClassLikeSymbol) -> ShortenStrategy = {
            if (it.classId?.isNestedClass == true) {
                SHORTEN_IF_ALREADY_IMPORTED
            } else {
                SHORTEN_AND_IMPORT
            }
        }

        @KaIdeApi
        public val defaultCallableShortenStrategy: (KaCallableSymbol) -> ShortenStrategy = { symbol ->
            when (symbol) {
                is KaEnumEntrySymbol -> SHORTEN_IF_ALREADY_IMPORTED

                is KaConstructorSymbol -> {
                    val isNestedClassConstructor = symbol.containingClassId?.isNestedClass == true

                    if (isNestedClassConstructor) {
                        SHORTEN_IF_ALREADY_IMPORTED
                    } else {
                        SHORTEN_AND_IMPORT
                    }
                }

                else -> {
                    val isNotTopLevel = symbol.callableId?.classId != null

                    if (isNotTopLevel) {
                        SHORTEN_IF_ALREADY_IMPORTED
                    } else {
                        SHORTEN_AND_IMPORT
                    }
                }
            }
        }
    }
}

/**
 * A class to keep a [KtUserType] to shorten and what shape the shortened result has to be. [shortenedReference] is the expected result of
 * shortening in a string form. If [shortenedReference] is null, it means the shortening will simply delete the qualifier. Note that
 * currently the only usage of [shortenedReference] is the case we have the import-alias. For example, [shortenedReference] will be
 * "AliasType" when we shorten:
 * ```
 * import my.package.NewType as AliasType
 * ... my.package.Ne<caret>wType ... // -> we can replace this with `AliasType`.
 * ```
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
public data class TypeToShortenInfo(val typeToShorten: SmartPsiElementPointer<KtUserType>, val shortenedReference: String?)

/**
 * A class to keep a [KtDotQualifiedExpression] to shorten and what shape the shortened result has to be. [shortenedReference] is the
 * expected result of shortening in a string form. If [shortenedReference] is null, it means the shortening will simply delete the
 * qualifier. Note that currently the only usage of [shortenedReference] is the case we have the import-alias. For example,
 * [shortenedReference] will be "bar" when we shorten:
 * ```
 * import my.package.foo as bar
 * ... my.package.fo<caret>o ... // -> we can replace this with `bar`.
 * ```
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
public data class QualifierToShortenInfo(
    val qualifierToShorten: SmartPsiElementPointer<KtDotQualifiedExpression>,
    val shortenedReference: String?,
)

/**
 * A class with a reference to [KtThisExpression] with a label qualifier ([KtThisExpression.labelQualifier]) that can be safely removed
 * without changing the semantics of the code.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
public data class ThisLabelToShortenInfo(
    val labelToShorten: SmartPsiElementPointer<KtThisExpression>,
)

/**
 * The result of [collectPossibleReferenceShortenings][KaReferenceShortener.collectPossibleReferenceShortenings]:
 * the imports to add to the [target file][targetFile] and the references to shorten in it.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface ShortenCommand {
    public val targetFile: SmartPsiElementPointer<KtFile>
    public val importsToAdd: Set<FqName>
    public val starImportsToAdd: Set<FqName>
    public val listOfTypeToShortenInfo: List<TypeToShortenInfo>
    public val listOfQualifierToShortenInfo: List<QualifierToShortenInfo>
    public val thisLabelsToShorten: List<ThisLabelToShortenInfo>
    public val kDocQualifiersToShorten: List<SmartPsiElementPointer<KDocName>>

    public val isEmpty: Boolean
        get() = listOfTypeToShortenInfo.isEmpty() &&
                listOfQualifierToShortenInfo.isEmpty() &&
                thisLabelsToShorten.isEmpty() &&
                kDocQualifiersToShorten.isEmpty()
}

/**
 * Collects possible references to shorten.
 *
 * See [defaultClassShortenStrategy] and [defaultCallableShortenStrategy]
 * for the default shortening logic.
 *
 * Also see `org.jetbrains.kotlin.idea.base.analysis.api.utils.shortenReferences` and functions around it.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@KaIdeApi
context(session: KaSession)
public fun collectPossibleReferenceShortenings(
    file: KtFile,
    selection: TextRange = file.textRange,
    shortenOptions: ShortenOptions = ShortenOptions.DEFAULT,
    classShortenStrategy: (KaClassLikeSymbol) -> ShortenStrategy = defaultClassShortenStrategy,
    callableShortenStrategy: (KaCallableSymbol) -> ShortenStrategy = defaultCallableShortenStrategy
): ShortenCommand {
    @OptIn(KaImplementationDetail::class)
    return internals.referenceShortener.collectPossibleReferenceShortenings(
        file, selection, shortenOptions, classShortenStrategy, callableShortenStrategy,
    )
}

/**
 * Collects possible references to shorten in [element]s text range.
 *
 * See [defaultClassShortenStrategy] and [defaultCallableShortenStrategy]
 * for the default shortening logic.
 *
 * Also see `org.jetbrains.kotlin.idea.base.analysis.api.utils.shortenReferences` and functions around it.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@KaIdeApi
context(session: KaSession)
public fun collectPossibleReferenceShorteningsInElement(
    element: KtElement,
    shortenOptions: ShortenOptions = ShortenOptions.DEFAULT,
    classShortenStrategy: (KaClassLikeSymbol) -> ShortenStrategy = defaultClassShortenStrategy,
    callableShortenStrategy: (KaCallableSymbol) -> ShortenStrategy = defaultCallableShortenStrategy
): ShortenCommand {
    @OptIn(KaImplementationDetail::class)
    return internals.referenceShortener.collectPossibleReferenceShorteningsInElement(
        element, shortenOptions, classShortenStrategy, callableShortenStrategy,
    )
}
