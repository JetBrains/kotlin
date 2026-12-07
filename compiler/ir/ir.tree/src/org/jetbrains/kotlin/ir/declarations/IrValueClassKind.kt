/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

/**
 * Tells whether an [IrClass] is a value class, and of which kind.
 */
enum class IrValueClassKind {
    /**
     * Not a value class.
     */
    REGULAR,

    /**
     * An inline value class: `inline value class` or `@JvmInline value class`.
     */
    INLINE,

    /**
     * A full value class: `value class` which is not inline.
     */
    FULL,
}
