/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import com.intellij.openapi.diagnostic.ExceptionWithAttachments
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.InvalidFirElementTypeException
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.throwUnexpectedFirElementError
import org.junit.jupiter.api.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class ExceptionPlatformSupportTest {
    @OptIn(KaImplementationDetail::class)
    @Test
    fun invalidFirElementTypeExceptionIsAnExceptionWithAttachments() {
        val exception: Throwable = assertFailsWith<InvalidFirElementTypeException> { throwUnexpectedFirElementError("bad") }

        val attachment = assertNotNull(exception as? ExceptionWithAttachments).attachments.single()
        assertEquals("info.txt", attachment.path)
        val content = String(attachment.bytes, Charsets.UTF_8)
        assertContains(content, "- element:")
        assertContains(content, "bad")
    }
}
