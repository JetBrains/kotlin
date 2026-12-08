/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import kotlin.jvm.JvmExposeBoxed
import kotlin.jvm.JvmInline

/**
 * An immutable wrapper around [BitSet] for efficient syntax ID management (fast `contains` operations).
 *
 * Analogue of `com.intellij.platform.syntax.SyntaxElementTypeSet` and `com.intellij.psi.tree.TokenSet`
 * but without dependency on specific nodes.
 *
 * Currently, the max [org.jetbrains.kotlin.syntax.SyntaxId] is < 300 ([KDocSyntaxNodeTypeIds.KDOC_NAME]),
 * so the underlying BitSet array has at most 5 words (40 bytes).
 *
 * [BasicSyntaxElementTypeIds.NO_ID] denotes the absence of an ID rather than a specific element type, so it can't be added
 * to the set, and [contains] always returns `false` for it.
 *
 * Iteration is not intended for hot paths: the set is boxed when used as an [Iterable],
 * and each ID is boxed by the [Iterator]. Use [contains] for fast checks.
 */
@OptIn(ExperimentalStdlibApi::class)
@JvmInline
@JvmExposeBoxed
public value class SyntaxIdSet private constructor(private val bits: BitSet) : Iterable<SyntaxId> {
    public operator fun contains(id: SyntaxId): Boolean =
        id > BasicSyntaxElementTypeIds.NO_ID && bits.get(id)

    public operator fun plus(id: SyntaxId): SyntaxIdSet {
        require(id > BasicSyntaxElementTypeIds.NO_ID)
        if (id in this) return this

        val copy = BitSet()
        copy.or(bits)
        copy.set(id)
        return SyntaxIdSet(copy)
    }

    public operator fun plus(other: SyntaxIdSet): SyntaxIdSet {
        val union = BitSet()
        union.or(bits)
        union.or(other.bits)
        return SyntaxIdSet(union)
    }

    override fun iterator(): Iterator<SyntaxId> = object : Iterator<SyntaxId> {
        private var nextId = bits.nextSetBit(0)

        override fun hasNext(): Boolean = nextId >= 0

        override fun next(): SyntaxId {
            val id = nextId
            if (id < 0) throw NoSuchElementException()
            nextId = bits.nextSetBit(id + 1)
            return id
        }
    }

    @JvmExposeBoxed
    public companion object {
        public fun of(vararg ids: SyntaxId): SyntaxIdSet {
            val bits = BitSet()
            for (id in ids) {
                require(id > BasicSyntaxElementTypeIds.NO_ID)
                bits.set(id)
            }
            return SyntaxIdSet(bits)
        }
    }
}
