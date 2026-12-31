/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils.exceptions

import java.util.ServiceLoader
import java.util.concurrent.CancellationException

/**
 * The parts of the exception handling which depend on the IntelliJ Platform. The implementation in `:core:error.handling-psi` is found
 * with [ServiceLoader]; its exceptions also implement IntelliJ's `ExceptionWithAttachments`, so that the loggers of the IDE report the
 * attachments. Without it, the exceptions are plain ones.
 */
interface ExceptionPlatformSupport {
    fun createIllegalStateException(message: String, cause: Throwable? = null): KotlinIllegalStateExceptionWithAttachments

    fun createIllegalArgumentException(message: String, cause: Throwable? = null): KotlinIllegalArgumentExceptionWithAttachments

    fun createRuntimeException(message: String, cause: Throwable? = null): KotlinRuntimeExceptionWithAttachments

    fun isIntellijPlatformException(throwable: Throwable): Boolean

    companion object {
        val instance: ExceptionPlatformSupport by lazy {
            ServiceLoader.load(ExceptionPlatformSupport::class.java, ExceptionPlatformSupport::class.java.classLoader).firstOrNull()
                ?: DefaultExceptionPlatformSupport
        }
    }
}

private object DefaultExceptionPlatformSupport : ExceptionPlatformSupport {
    override fun createIllegalStateException(message: String, cause: Throwable?): KotlinIllegalStateExceptionWithAttachments =
        KotlinIllegalStateExceptionWithAttachments(message, cause)

    override fun createIllegalArgumentException(message: String, cause: Throwable?): KotlinIllegalArgumentExceptionWithAttachments =
        KotlinIllegalArgumentExceptionWithAttachments(message, cause)

    override fun createRuntimeException(message: String, cause: Throwable?): KotlinRuntimeExceptionWithAttachments =
        KotlinRuntimeExceptionWithAttachments(message, cause)

    override fun isIntellijPlatformException(throwable: Throwable): Boolean = throwable is CancellationException
}
