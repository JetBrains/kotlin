/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import org.jetbrains.kotlin.kapt.base.util.KaptLogger
import javax.annotation.processing.Messager
import javax.lang.model.element.AnnotationMirror
import javax.lang.model.element.AnnotationValue
import javax.lang.model.element.Element
import javax.lang.model.element.QualifiedNameable
import javax.tools.Diagnostic

internal class ClassfileMessager(private val logger: KaptLogger) : Messager {
    var errorRaised: Boolean = false
        private set

    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence) =
        printMessage(kind, msg, null, null, null)

    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence, e: Element?) =
        printMessage(kind, msg, e, null, null)

    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence, e: Element?, a: AnnotationMirror?) =
        printMessage(kind, msg, e, a, null)

    override fun printMessage(kind: Diagnostic.Kind, msg: CharSequence, e: Element?, a: AnnotationMirror?, v: AnnotationValue?) {
        val [writer, label] = when (kind) {
            Diagnostic.Kind.ERROR -> {
                errorRaised = true
                logger.errorWriter to "error"
            }
            Diagnostic.Kind.WARNING, Diagnostic.Kind.MANDATORY_WARNING -> logger.warnWriter to "warning"
            Diagnostic.Kind.NOTE -> logger.infoWriter to "Note"
            else -> logger.infoWriter to null
        }
        // Class files carry no source positions, so the element's name stands in for one.
        writer.println(listOfNotNull(e?.describe(), label, msg).joinToString(": "))
        writer.flush()
    }

    private fun Element.describe(): String =
        if (this is QualifiedNameable) qualifiedName.toString()
        else "${enclosingElement.describe()}.$simpleName"
}
