/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:kotlin.jvm.JvmMultifileClass
@file:kotlin.jvm.JvmName("PreconditionsKt")

package kotlin

import kotlin.contracts.contract

/**
 * Throws an [IllegalArgumentException] if the [value] is false.
 *
 * @sample samples.misc.Preconditions.failRequireWithoutLazyMessage
 */
@kotlin.internal.InlineOnly
public inline fun require(value: Boolean): Unit {
    contract {
        returns() implies value
    }
    require(value) { "Failed requirement." }
}

/**
 * Throws an [IllegalArgumentException] with the result of calling [lazyMessage] if the [value] is false.
 *
 * @sample samples.misc.Preconditions.failRequireWithLazyMessage
 */
@kotlin.internal.InlineOnly
public inline fun require(value: Boolean, lazyMessage: () -> Any): Unit {
    contract {
        returns() implies value
    }
    if (!value) {
        val message = lazyMessage()
        throw IllegalArgumentException(message.toString())
    }
}

/**
 * Throws an [IllegalArgumentException] if the [value] is null. Otherwise returns the not null value.
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
public inline fun <T : Any> requireNotNull(value: T?): T {
    contract {
        returns() implies (value != null)
    }
    return requireNotNull(value) { "Required value was null." }
}

/**
 * Throws an [IllegalArgumentException] with the result of calling [lazyMessage] if the [value] is null. Otherwise
 * returns the not null value.
 *
 * @sample samples.misc.Preconditions.failRequireNotNullWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
public inline fun <T : Any> requireNotNull(value: T?, lazyMessage: () -> Any): T {
    contract {
        returns() implies (value != null)
    }

    if (value == null) {
        val message = lazyMessage()
        throw IllegalArgumentException(message.toString())
    } else {
        return value
    }
}

/**
 * Throws an [IllegalArgumentException] if the [value] is a [RichError].
 * Otherwise returns the [non-error][NonError] value.
 *
 * The cause of the exception is set to [RichErrorException] containing the [RichError].
 * This behavior may change in the future if rich errors obtain more specific exception types associated with them.
 *
 * @sample samples.misc.Preconditions.failRequireNotErrorWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public inline fun <T : NonError?, E: RichError> requireNotError(value: (T | E)): T {
    contract {
        returns() implies (value is NonError?)
    }
    // TODO: return requireNotError(value) { "Required non-erroneous value was a RichError." }
    if (value is RichError) {
        throw IllegalArgumentException("Required non-erroneous value was a RichError.", RichErrorException(value))
    } else {
        return value
    }
}

/**
 * Throws an [IllegalArgumentException] with the result of calling [lazyMessage] if the [value] is a [RichError].
 * Otherwise returns the [non-error][NonError] value.
 *
 * The cause of the exception is set to [RichErrorException] containing the [RichError].
 * This behavior may change in the future if rich errors obtain more specific exception types associated with them.
 *
 * @sample samples.misc.Preconditions.failRequireNotErrorWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public inline fun <T : NonError?, E: RichError> requireNotError(value: (T | E), lazyMessage: (E) -> Any): T {
    contract {
        returns() implies (value is NonError?)
    }
    if (value is RichError) {
        val message = lazyMessage(value as E /* TODO: remove `as E` */)
        throw IllegalArgumentException(message.toString(), RichErrorException(value))
    } else {
        return value
    }
}

/**
 * Throws an [IllegalStateException] if the [value] is false.
 *
 * @sample samples.misc.Preconditions.failCheckWithLazyMessage
 */
@kotlin.internal.InlineOnly
public inline fun check(value: Boolean): Unit {
    contract {
        returns() implies value
    }
    if (!value) {
        throw IllegalStateException("Check failed.")
    }
}

/**
 * Throws an [IllegalStateException] with the result of calling [lazyMessage] if the [value] is false.
 *
 * @sample samples.misc.Preconditions.failCheckWithLazyMessage
 */
@kotlin.internal.InlineOnly
public inline fun check(value: Boolean, lazyMessage: () -> Any): Unit {
    contract {
        returns() implies value
    }
    if (!value) {
        val message = lazyMessage()
        throw IllegalStateException(message.toString())
    }
}

/**
 * Throws an [IllegalStateException] if the [value] is null. Otherwise
 * returns the not null value.
 *
 * @sample samples.misc.Preconditions.failCheckWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
public inline fun <T : Any> checkNotNull(value: T?): T {
    contract {
        returns() implies (value != null)
    }
    return checkNotNull(value) { "Required value was null." }
}

/**
 * Throws an [IllegalStateException] with the result of calling [lazyMessage]  if the [value] is null. Otherwise
 * returns the not null value.
 *
 * @sample samples.misc.Preconditions.failCheckWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
public inline fun <T : Any> checkNotNull(value: T?, lazyMessage: () -> Any): T {
    contract {
        returns() implies (value != null)
    }

    if (value == null) {
        val message = lazyMessage()
        throw IllegalStateException(message.toString())
    } else {
        return value
    }
}

/**
 * Throws an [IllegalStateException] if the [value] is a [RichError].
 * Otherwise returns the [non-error][NonError] value.
 *
 * The cause of the exception is set to [RichErrorException] containing the [RichError].
 * This behavior may change in the future if rich errors obtain more specific exception types associated with them.
 *
 * @sample samples.misc.Preconditions.failCheckNotErrorWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public inline fun <T : NonError?, E: RichError> checkNotError(value: (T | E)): T {
    contract {
        returns() implies (value is NonError?)
    }
    // TODO: return checkNotError(value) { "Required non-erroneous value was a RichError." }
    if (value is RichError) {
        throw IllegalStateException("Required non-erroneous value was a RichError.", RichErrorException(value))
    } else {
        return value
    }
}

/**
 * Throws an [IllegalStateException] with the result of calling [lazyMessage] if the [value] is a [RichError].
 * Otherwise returns the [non-error][NonError] value.
 *
 * The cause of the exception is set to [RichErrorException] containing the [RichError].
 * This behavior may change in the future if rich errors obtain more specific exception types associated with them.
 *
 * @sample samples.misc.Preconditions.failCheckNotErrorWithLazyMessage
 */
@kotlin.internal.InlineOnly
@IgnorableReturnValue
@SinceKotlin("2.5")
@ExperimentalRichErrorApi
public inline fun <T : NonError?, E: RichError> checkNotError(value: (T | E), lazyMessage: (E) -> Any): T {
    contract {
        returns() implies (value is NonError?)
    }
    if (value is RichError) {
        val message = lazyMessage(value as E /* TODO: remove `as E` */)
        throw IllegalStateException(message.toString(), RichErrorException(value))
    } else {
        return value
    }
}

/**
 * Throws an [IllegalStateException] with the given [message].
 *
 * @sample samples.misc.Preconditions.failWithError
 */
@kotlin.internal.InlineOnly
public inline fun error(message: Any): Nothing = throw IllegalStateException(message.toString())
