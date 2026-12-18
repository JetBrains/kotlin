/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.resolution

import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeToken
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.resolution.KaPartiallyAppliedSymbol
import org.jetbrains.kotlin.analysis.api.resolution.KaReceiverValue
import org.jetbrains.kotlin.analysis.api.resolution.KaSimpleCall
import org.jetbrains.kotlin.analysis.api.signatures.KaCallableSignature
import org.jetbrains.kotlin.analysis.api.signatures.KaFunctionSignature
import org.jetbrains.kotlin.analysis.api.signatures.KaVariableSignature
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol

@Suppress("DEPRECATION")
internal class KaFirPartiallyAppliedSymbol<out S : KaCallableSymbol, out C : KaCallableSignature<S>>(
    private val backingSignature: C,
    dispatchReceiver: KaReceiverValue?,
    extensionReceiver: KaReceiverValue?,
    contextArguments: List<KaReceiverValue>,
) : KaPartiallyAppliedSymbol<S, C> {
    private val backingDispatchReceiver: KaReceiverValue? = dispatchReceiver
    private val backingExtensionReceiver: KaReceiverValue? = extensionReceiver
    private val backingContextArguments: List<KaReceiverValue> = contextArguments
    override val token: KaLifetimeToken get() = backingSignature.token

    override val signature: C get() = withValidityAssertion { backingSignature }
    override val dispatchReceiver: KaReceiverValue? get() = withValidityAssertion { backingDispatchReceiver }
    override val extensionReceiver: KaReceiverValue? get() = withValidityAssertion { backingExtensionReceiver }
    override val contextArguments: List<KaReceiverValue> get() = withValidityAssertion { backingContextArguments }

    val symbol: S get() = withValidityAssertion { backingSignature.symbol }
}

internal typealias KaFirPartiallyAppliedFunctionSymbol<S> = KaFirPartiallyAppliedSymbol<S, KaFunctionSignature<S>>

internal typealias KaFirPartiallyAppliedVariableSymbol<S> = KaFirPartiallyAppliedSymbol<S, KaVariableSignature<S>>

internal val <S : KaCallableSymbol, C : KaCallableSignature<S>> KaSimpleCall<S, C>.asPartiallyAppliedSymbol: KaFirPartiallyAppliedSymbol<S, C>
    get() = KaFirPartiallyAppliedSymbol(signature, dispatchReceiver, extensionReceiver, contextArguments)
