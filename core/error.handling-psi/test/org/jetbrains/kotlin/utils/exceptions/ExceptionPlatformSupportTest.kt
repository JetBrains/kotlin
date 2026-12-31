/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils.exceptions

import com.intellij.openapi.diagnostic.ExceptionWithAttachments
import com.intellij.openapi.progress.ProcessCanceledException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExceptionPlatformSupportTest {
    @Test
    fun exceptionCreatedThroughServiceIsAnExceptionWithAttachments() {
        val exception = assertFailsWith<IllegalArgumentException> {
            errorWithAttachment("m") {
                withEntry("a", "b")
            }
        }

        val withAttachments = assertNotNull(exception as? ExceptionWithAttachments)
        val attachment = withAttachments.attachments.single()
        assertEquals("info.txt", attachment.path)
        val content = String(attachment.bytes, Charsets.UTF_8)
        assertContains(content, "- a:")
        assertContains(content, "b")
    }

    @Test
    fun attachmentsOfCauseAreCopied() {
        val cause = ExceptionPlatformSupport.instance.createIllegalArgumentException("cause", null)
        cause.withAttachment("c", "v")

        val exception = assertFailsWith<IllegalArgumentException> {
            errorWithAttachment("m", cause)
        }

        val withAttachments = assertNotNull(exception as? ExceptionWithAttachments)
        val paths = withAttachments.attachments.map { it.path }
        assertContains(paths, "case_c")
        assertContains(paths, "causeThrowable")
        val copied = withAttachments.attachments.single { it.path == "case_c" }
        assertEquals("v", String(copied.bytes, Charsets.UTF_8))
    }

    @Test
    fun legacyExceptionIsAnExceptionWithAttachments() {
        val exception: Throwable = org.jetbrains.kotlin.utils.KotlinExceptionWithAttachments("m").withAttachment("a", "b")

        val attachment = assertNotNull(exception as? ExceptionWithAttachments).attachments.single()
        assertEquals("a", attachment.path)
        assertEquals("b", String(attachment.bytes, Charsets.UTF_8))
    }

    @Test
    fun processCanceledExceptionIsReportedAsMustRethrow() {
        val exception = ProcessCanceledException()
        assertTrue(shouldIjPlatformExceptionBeRethrown(exception))
        assertSame(exception, assertFailsWith<ProcessCanceledException> { rethrowIntellijPlatformExceptionIfNeeded(exception) })
    }
}
