/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils.exceptions

import com.intellij.openapi.diagnostic.Attachment
import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.ExceptionWithAttachments
import com.intellij.openapi.project.IndexNotReadyException
import java.util.concurrent.CancellationException

class IntellijExceptionPlatformSupport : ExceptionPlatformSupport {
    override fun createIllegalStateException(message: String, cause: Throwable?): KotlinIllegalStateExceptionWithAttachments =
        IntellijKotlinIllegalStateExceptionWithAttachments(message, cause)

    override fun createIllegalArgumentException(message: String, cause: Throwable?): KotlinIllegalArgumentExceptionWithAttachments =
        IntellijKotlinIllegalArgumentExceptionWithAttachments(message, cause)

    override fun createRuntimeException(message: String, cause: Throwable?): KotlinRuntimeExceptionWithAttachments =
        IntellijKotlinRuntimeExceptionWithAttachments(message, cause)

    override fun isIntellijPlatformException(throwable: Throwable): Boolean =
        throwable is CancellationException || throwable is ControlFlowException || throwable is IndexNotReadyException
}

private class IntellijKotlinIllegalStateExceptionWithAttachments(
    message: String?,
    cause: Throwable?,
) : KotlinIllegalStateExceptionWithAttachments(message, cause), ExceptionWithAttachments {
    override fun getAttachments(): Array<Attachment> = mutableAttachments.toIjAttachments()
}

private class IntellijKotlinRuntimeExceptionWithAttachments(
    message: String?,
    cause: Throwable?,
) : KotlinRuntimeExceptionWithAttachments(message, cause), ExceptionWithAttachments {
    override fun getAttachments(): Array<Attachment> = mutableAttachments.toIjAttachments()
}

/**
 * The base for exception classes that the loggers of the IDE must report with the attachments: only the exceptions created through
 * [ExceptionPlatformSupport] implement [ExceptionWithAttachments] on their own.
 */
open class IntellijKotlinIllegalArgumentExceptionWithAttachments(
    message: String?,
    cause: Throwable? = null,
) : KotlinIllegalArgumentExceptionWithAttachments(message, cause), ExceptionWithAttachments {
    override fun getAttachments(): Array<Attachment> = mutableAttachments.toIjAttachments()
}

internal fun List<ExceptionAttachment>.toIjAttachments(): Array<Attachment> =
    map { Attachment(it.name, it.content) }.toTypedArray()
