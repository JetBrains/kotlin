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

internal class ClassfileMessager(private val logger: KaptLogger, private val sourceLocation: (Any) -> String?) : Messager {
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
        // The Kotlin source position if known, else the element's name.
        val location = e?.let { it.location() ?: it.describe() }
        writer.println(listOfNotNull(location, label, msg).joinToString(": "))
        writer.flush()
    }

    /** The position of the nearest enclosing class, method or field. */
    private fun Element.location(): String? {
        var element: Element? = this
        while (element != null) {
            when (element) {
                is KaptTypeElement -> return sourceLocation(element.node)
                is KaptExecutableElement -> return sourceLocation(element.node)
                is KaptFieldElement -> return sourceLocation(element.node)
            }
            element = element.enclosingElement
        }
        return null
    }

    private fun Element.describe(): String =
        if (this is QualifiedNameable) qualifiedName.toString()
        else "${enclosingElement.describe()}.$simpleName"
}
