/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

/**
 * A backend exception that needs no more information about the place where it happened: its message already has it, or the error has
 * already been reported. The backend phases rethrow such exceptions as is instead of wrapping them.
 */
abstract class BackendExceptionWithContext(message: String, cause: Throwable?) : RuntimeException(message, cause)
