/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.properties.internal

import kotlin.internal.UsedFromCompilerGeneratedCode

/**
 * Returns a sentinel value representing an uninitialized `lateinit val` property state.
 *
 * Refer to [KEEP-0455](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0455-lateinit-val.md#compilation-strategy)
 * for additional information about `lateinit val`s and `UNINITIALIZED` value.
 *
 * ### Implementation details
 * On JVM, the returned value is serializable.
 *
 * On Native and Wasm, the returned value is a singleton object.
 *
 * On JS, the function is implemented as a compiler intrinsic.
 */
@PublishedApi
@SinceKotlin("2.5")
@UsedFromCompilerGeneratedCode
internal expect fun getUninitializedSentinelObject(): Any
