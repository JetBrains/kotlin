/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaIdeApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeToken
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.types.KaSubstitutor
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtSimpleNameExpression

/**
 * The session component which creates [KaCompletionExtensionCandidateChecker]s for code completion.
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
public interface KaCompletionCandidateChecker : KaLifetimeOwner {
    /**
     * Returns an extension applicability checker for the given context [nameExpression].
     * The function is meant to only be used for providing auto-completion for Kotlin in IntelliJ IDEA.
     *
     * The returned checker does not cache the results for individual callable candidates.
     *
     * @param originalFile The file being edited.
     * @param nameExpression The expression under the caret in an in-memory copy of [originalFile]
     *     with a placeholder identifier inserted. Also see `CompletionUtilCore.DUMMY_IDENTIFIER` in IntelliJ IDEA.
     * @param explicitReceiver A receiver expression, if available (also from the in-memory copy of [originalFile]).
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.components.createExtensionCandidateChecker'" +
                " from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "createExtensionCandidateChecker(originalFile, nameExpression, explicitReceiver)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.components.createExtensionCandidateChecker",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaIdeApi
    public fun createExtensionCandidateChecker(
        originalFile: KtFile,
        nameExpression: KtSimpleNameExpression,
        explicitReceiver: KtExpression?,
    ): KaCompletionExtensionCandidateChecker
}

/**
 * Checks whether extension callables are applicable as completion candidates at the position the checker was created for.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaCompletionExtensionCandidateChecker : KaLifetimeOwner {
    /**
     * Checks if the given [candidate] is applicable as an extension callable in the current context.
     */
    @KaIdeApi
    @KaExperimentalApi
    public fun computeApplicability(candidate: KaCallableSymbol): KaExtensionApplicabilityResult
}

/**
 * Represents the result of checking the applicability of an extension callable in a specific context.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaIdeApi
@KaExperimentalApi
public sealed class KaExtensionApplicabilityResult : KaLifetimeOwner {
    @KaIdeApi
    @KaExperimentalApi
    public sealed class Applicable : KaExtensionApplicabilityResult() {
        public abstract val receiverCastRequired: Boolean

        @KaExperimentalApi
        public abstract val substitutor: KaSubstitutor
    }

    @KaIdeApi
    @KaExperimentalApi
    public class ApplicableAsExtensionCallable(
        substitutor: KaSubstitutor,
        receiverCastRequired: Boolean,
        override val token: KaLifetimeToken,
    ) : Applicable() {
        private val backingSubstitutor: KaSubstitutor = substitutor
        private val backingReceiverCastRequired: Boolean = receiverCastRequired

        override val substitutor: KaSubstitutor get() = withValidityAssertion { backingSubstitutor }
        override val receiverCastRequired: Boolean get() = withValidityAssertion { backingReceiverCastRequired }
    }

    @KaIdeApi
    @KaExperimentalApi
    public class ApplicableAsFunctionalVariableCall(
        substitutor: KaSubstitutor,
        receiverCastRequired: Boolean,
        override val token: KaLifetimeToken,
    ) : Applicable() {
        private val backingSubstitutor: KaSubstitutor = substitutor
        private val backingReceiverCastRequired: Boolean = receiverCastRequired

        override val substitutor: KaSubstitutor get() = withValidityAssertion { backingSubstitutor }
        override val receiverCastRequired: Boolean get() = withValidityAssertion { backingReceiverCastRequired }
    }

    @KaIdeApi
    @KaExperimentalApi
    public class NonApplicable(
        override val token: KaLifetimeToken,
    ) : KaExtensionApplicabilityResult()
}

/**
 * Returns an extension applicability checker for the given context [nameExpression].
 * The function is meant to only be used for providing auto-completion for Kotlin in IntelliJ IDEA.
 *
 * The returned checker does not cache the results for individual callable candidates.
 *
 * @param originalFile The file being edited.
 * @param nameExpression The expression under the caret in an in-memory copy of [originalFile]
 *     with a placeholder identifier inserted. Also see `CompletionUtilCore.DUMMY_IDENTIFIER` in IntelliJ IDEA.
 * @param explicitReceiver A receiver expression, if available (also from the in-memory copy of [originalFile]).
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@KaIdeApi
context(session: KaSession)
public fun createExtensionCandidateChecker(
    originalFile: KtFile,
    nameExpression: KtSimpleNameExpression,
    explicitReceiver: KtExpression?,
): KaCompletionExtensionCandidateChecker {
    return with(session) {
        createExtensionCandidateChecker(
            originalFile = originalFile,
            nameExpression = nameExpression,
            explicitReceiver = explicitReceiver,
        )
    }
}
