/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.ir2wasm

import org.jetbrains.kotlin.ir.declarations.IdSignatureRetriever
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.IdSignatureRenderer
import org.jetbrains.kotlin.ir.util.render

abstract class WasmCodegenContext(private val idSignatureRetriever: IdSignatureRetriever) {
    protected fun IrSymbol.getReferenceKey(): IdSignature =
        idSignatureRetriever.declarationSignature(this.owner as IrDeclaration)!!
}

/**
 * Renders this signature to a string to compute the names and the IDs that must be the same in all separately compiled
 * Wasm modules and in all incremental compilation rounds: the names of cross-module imports and exports, type IDs,
 * callable reference IDs, the order of types in a recursive type group, etc.
 *
 * Don't use [IdSignature.toString] for that. It renders [IdSignature.CommonSignature.description] if it is present,
 * and [IdSignature.CommonSignature.id] otherwise. But the description does not take part in
 * [IdSignature.CommonSignature.equals], and it is not always available. For example, the signatures restored from
 * the incremental compilation cache don't have it. So, two equal signatures of the same declaration may be rendered
 * by [IdSignature.toString] differently, depending on where each of them comes from.
 *
 * This function never renders the description, so equal signatures are always rendered equally.
 */
internal fun IdSignature.renderForLinkage(): String = render(IdSignatureRenderer.LEGACY)
