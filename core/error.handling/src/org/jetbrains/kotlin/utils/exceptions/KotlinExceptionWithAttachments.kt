/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils.exceptions

interface KotlinExceptionWithAttachments {
    val mutableAttachments: MutableList<ExceptionAttachment>

    fun withAttachment(name: String, content: Any?): KotlinExceptionWithAttachments {
        mutableAttachments.add(ExceptionAttachment(name, content?.toString() ?: "<null>"))
        return this
    }
}

/** Copies the attachments of [from], if it has any, and attaches its stack trace. */
fun KotlinExceptionWithAttachments.withAttachmentsFrom(from: Throwable?) {
    if (from is KotlinExceptionWithAttachments) {
        from.mutableAttachments.mapTo(mutableAttachments) { ExceptionAttachment("case_${it.name}", it.content) }
    }
    if (from != null) {
        withAttachment("causeThrowable", from.stackTraceToString())
    }
}

open class KotlinIllegalStateExceptionWithAttachments : IllegalStateException, KotlinExceptionWithAttachments {
    final override val mutableAttachments = mutableListOf<ExceptionAttachment>()

    constructor(message: String) : super(message)

    constructor(message: String?, cause: Throwable?) : super(message, cause) {
        withAttachmentsFrom(cause)
    }
}

open class KotlinRuntimeExceptionWithAttachments : RuntimeException, KotlinExceptionWithAttachments {
    final override val mutableAttachments = mutableListOf<ExceptionAttachment>()

    constructor(message: String) : super(message)

    constructor(message: String?, cause: Throwable?) : super(message, cause) {
        withAttachmentsFrom(cause)
    }
}

open class KotlinIllegalArgumentExceptionWithAttachments : IllegalArgumentException, KotlinExceptionWithAttachments {
    final override val mutableAttachments = mutableListOf<ExceptionAttachment>()

    constructor(message: String) : super(message)

    constructor(message: String?, cause: Throwable?) : super(message, cause) {
        withAttachmentsFrom(cause)
    }
}
