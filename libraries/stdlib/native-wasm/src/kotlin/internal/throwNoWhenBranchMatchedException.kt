/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.internal

@Suppress("DEPRECATION_ERROR")
@PublishedApi
@UsedFromCompilerGeneratedCode
@SinceKotlin("2.5")
internal actual fun throwNoWhenBranchMatchedException(subject: Any?): Nothing {
    throw NoWhenBranchMatchedException("No branch matched for subject: $subject")
}

// Klibs compiled with Kotlin 2.5.0 call this overload.
@Deprecated("Use the overload with a nullable parameter.", level = DeprecationLevel.HIDDEN)
@PublishedApi
@UsedFromCompilerGeneratedCode
@SinceKotlin("2.5")
internal fun throwNoWhenBranchMatchedException(subject: Any): Nothing {
    throwNoWhenBranchMatchedException(subject as Any?)
}
