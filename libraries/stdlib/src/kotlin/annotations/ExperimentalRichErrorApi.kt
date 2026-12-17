/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin

import kotlin.annotation.AnnotationTarget.*


/**
 * This annotation marks the experimental API for handling [rich errors][RichError].
 * See [KEEP-462](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0462-rich-errors.md).
 *
 * Note that the experimental rich-error-related compiler features have to be enabled using
 * the compiler argument `-Xrich-errors`.
 *
 * Enabling `-Xrich-errors` automatically opts you into this experimental API.
 * Otherwise, any usage of a declaration annotated with `@ExperimentalRichErrorApi` must be accepted either by
 * annotating that usage with the [OptIn] annotation, e.g. `@OptIn(ExperimentalRichErrorApi::class)`,
 * or by using the compiler argument `-opt-in=kotlin.ExperimentalRichErrorApi`.
 */
@RequiresOptIn(
    "This API is related to the experimental feature \"rich errors\" (see KEEP-462) and may be changed or removed in any future release.",
    level = RequiresOptIn.Level.ERROR
)
@Retention(AnnotationRetention.BINARY)
@Target(
    CLASS,
    ANNOTATION_CLASS,
    PROPERTY,
    FIELD,
    LOCAL_VARIABLE,
    VALUE_PARAMETER,
    CONSTRUCTOR,
    FUNCTION,
    PROPERTY_GETTER,
    PROPERTY_SETTER,
    TYPEALIAS
)
@MustBeDocumented
@SinceKotlin("2.5")
public annotation class ExperimentalRichErrorApi

