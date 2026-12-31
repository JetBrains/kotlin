/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils.exceptions

/**
 * Some exceptions that originate from Intellij Platform should never be logged or handled and must always be rethrown.
 *
 * Examples of such exceptions include ProcessCanceledException and IndexNotReadyException.
 */
fun shouldIjPlatformExceptionBeRethrown(exception: Throwable): Boolean =
    ExceptionPlatformSupport.instance.isIntellijPlatformException(exception)

/** Rethrows the [exception] if [shouldIjPlatformExceptionBeRethrown]. */
fun rethrowIntellijPlatformExceptionIfNeeded(exception: Throwable) {
    if (shouldIjPlatformExceptionBeRethrown(exception)) {
        throw exception
    }
}
