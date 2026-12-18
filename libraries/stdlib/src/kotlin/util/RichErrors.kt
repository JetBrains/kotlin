/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalExtendedContracts::class)

package kotlin

import kotlin.contracts.*

/**
 * Returns the result of [transform] if `this` is [RichError], or `this` unchanged if it is not a [RichError].
 *
 * This is a shorthand for `if (this is RichError) transform(this) else this`.
 *
 * ## Usage
 *
 * [ifError] is to rich errors what `?:` is to `null` values and shares its use cases:
 *
 * - Handling errors with early returns: `loadData().ifError { return null }`.
 * - Providing an alternative value: `loadData().ifError { DefaultData }`.
 * - Falling back to a different strategy: `loadDataFromCache().ifError { requestData() }`.
 * - Throwing exceptions in response to errors:
 *   `loadData().ifError { throw IllegalStateException("Could not load data") }` (see also [checkNotError]).
 */
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public inline fun <T : NonError?, E : RichError, ER : RichError> (T | E).ifError(transform: (E) -> (T | ER)): T | ER {
    contract {
        callsInPlace(transform, InvocationKind.AT_MOST_ONCE)
        (this@ifError is RichError) holdsIn transform
    }
    return if (this is RichError) transform(this as E /* TODO: remove `as E` */) else this
}

/**
 * Returns the value of the receiver unchanged.
 *
 * The purpose of this overload is to detect the scenarios where [ifError] is invoked on values that are known
 * not to be a [RichError].
 */
@Deprecated(
    "This receiver can never be an error, an `ifError` call is redundant"
)
@kotlin.jvm.JvmName("ifErrorRedundant") // avoid platform declaration clash
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public inline fun <T : NonError?> T.ifError(transform: (RichError) -> Any?): T = this

/**
 * An exception caused by a [RichError].
 *
 * This class can be used to throw [RichError] values.
 *
 * In future releases, interactions between rich errors and exceptions may become enhanced.
 * Specifically, it may become possible to associate a specific exception type to a rich error:
 * for example, the throwable representation of `error class FileNotFound` could be the `FileNotFoundException`.
 * Then, [RichErrorException] would be the exception type associated with rich errors by default.
 * Please share your use case for converting rich errors into exceptions here:
 * <https://youtrack.jetbrains.com/issue/KT-92958>.
 */
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public class RichErrorException(
    /**
     * The [RichError] represented by this exception.
     */
    public val error: RichError,
    message: String? = null,
): RuntimeException(message) {
    override val message: String
        get() = super.message?.let { msg -> "$msg: $error" } ?: error.toString()
}

