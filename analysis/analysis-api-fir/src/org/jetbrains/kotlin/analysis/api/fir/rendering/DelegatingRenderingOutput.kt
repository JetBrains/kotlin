/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.rendering

import org.jetbrains.kotlin.analysis.api.rendering.KaPiece
import org.jetbrains.kotlin.analysis.api.rendering.KaRenderingOutput
import org.jetbrains.kotlin.analysis.api.rendering.KaTextAttribute

internal abstract class DelegatingRenderingOutput(protected val delegate: KaRenderingOutput) : KaRenderingOutput {
    override fun append(text: String, attributes: Set<KaTextAttribute>): KaRenderingOutput {
        delegate.append(text, attributes)
        return this
    }

    override fun space(): KaRenderingOutput {
        delegate.space()
        return this
    }

    override fun pushIndent(): KaRenderingOutput {
        delegate.pushIndent()
        return this
    }

    override fun popIndent(): KaRenderingOutput {
        delegate.popIndent()
        return this
    }

    override fun newLine(): KaRenderingOutput {
        delegate.newLine()
        return this
    }

    override fun enter(piece: KaPiece<*>) {
        delegate.enter(piece)
    }

    override fun leave(piece: KaPiece<*>) {
        delegate.leave(piece)
    }

    override fun group(children: KaPiece<*>, block: () -> Unit) {
        delegate.group(children, block)
    }
}
