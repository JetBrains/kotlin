/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import javax.annotation.processing.RoundEnvironment
import javax.lang.model.element.*

internal class ClassfileRoundEnvironment(
    private val rootElements: Set<Element>,
    private val processingOver: Boolean,
    private val errorRaised: Boolean,
    private val elements: ClassfileElements,
) : RoundEnvironment {
    /** Annotation interfaces present in this round, by qualified name. */
    val annotationTypes: MutableMap<String, TypeElement> = mutableMapOf()

    private val annotatedElements = mutableMapOf<String, MutableSet<Element>>()

    init {
        rootElements.forEach(::scan)
    }

    // Annotations on type parameters and method parameters count too.
    private fun scan(element: Element) {
        for (mirror in elements.getAllAnnotationMirrors(element)) {
            val type = mirror.annotationType.asElement()
            val name = type.qualifiedName.toString()
            annotationTypes[name] = type
            annotatedElements.getOrPut(name) { mutableSetOf() }.add(element)
        }
        if (element is Parameterizable) element.typeParameters.forEach(::scan)
        if (element is ExecutableElement) element.parameters.forEach(::scan)
        element.enclosedElements.forEach(::scan)
    }

    override fun processingOver(): Boolean = processingOver
    override fun errorRaised(): Boolean = errorRaised
    override fun getRootElements(): Set<Element> = rootElements

    override fun getElementsAnnotatedWith(a: TypeElement): Set<Element> {
        require(a.kind == ElementKind.ANNOTATION_TYPE) { "Not an annotation interface: $a" }
        return annotatedElements[a.qualifiedName.toString()].orEmpty()
    }

    override fun getElementsAnnotatedWith(a: Class<out Annotation>): Set<Element> {
        require(a.isAnnotation) { "Not an annotation interface: $a" }
        return annotatedElements[a.canonicalName].orEmpty()
    }
}
