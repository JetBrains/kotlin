/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.name.Name

/**
 * Packs multiple occurrences of an annotation class into its repeatable container.
 * The caller must ensure that annotation classes occurring more than once are repeatable.
 */
fun JvmBackendContext.packRepeatedAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation> {
    if (!state.classBuilderMode.generateBodies) return annotations
    if (annotations.size < 2) return annotations

    val annotationsByClass = annotations.groupByTo(mutableMapOf()) { it.classSymbol.owner }
    if (annotationsByClass.values.none { it.size > 1 }) return annotations

    val result = mutableListOf<IrAnnotation>()
    for (annotation in annotations) {
        val annotationClass = annotation.classSymbol.owner
        val grouped = annotationsByClass.remove(annotationClass) ?: continue
        if (grouped.size < 2) {
            result.add(grouped.single())
            continue
        }

        val containerConstructor = getRepeatedAnnotationContainerConstructor(annotationClass)
        result.add(wrapAnnotationEntriesInContainer(annotationClass, containerConstructor, grouped))
    }
    return result
}

/**
 * Returns the container class referenced by [jvmRepeatable], or `null` if the reference is malformed or unresolvable.
 */
fun getExplicitContainerClassOrNull(jvmRepeatable: IrAnnotation): IrClass? {
    val containerClassReference = jvmRepeatable.argumentMapping[Name.identifier("value")]
    if (containerClassReference !is IrClassReference) return null
    return (containerClassReference.symbol as? IrClassSymbol)?.owner
}

fun getExplicitContainerClass(jvmRepeatable: IrAnnotation): IrClass =
    getExplicitContainerClassOrNull(jvmRepeatable)
        ?: error("Repeatable annotation container must be a class: $jvmRepeatable")

/** Retains the container constructor before annotation lowering removes it. */
fun IrClass.saveContainerConstructor(containerClass: IrClass) {
    containerConstructor = checkNotNull(containerClass.primaryConstructor) {
        "Repeatable annotation container has no constructor: $containerClass"
    }
}

private fun JvmBackendContext.getRepeatedAnnotationContainerConstructor(annotationClass: IrClass): IrConstructor {
    annotationClass.containerConstructor?.let { return it }

    val jvmRepeatable = annotationClass.getAnnotation(JvmAnnotationNames.REPEATABLE_ANNOTATION)
    val containerClass = if (jvmRepeatable != null) {
        getExplicitContainerClass(jvmRepeatable)
    } else {
        check(annotationClass.hasAnnotation(StandardNames.FqNames.repeatable)) {
            "Annotation ${annotationClass.fqNameWhenAvailable ?: annotationClass.name} is applied several times on " +
                    "the same element, but is not repeatable. Make sure that either the annotation is repeatable, or " +
                    "that it's present only once."
        }
        cachedDeclarations.getRepeatedAnnotationSyntheticContainer(annotationClass)
    }
    return checkNotNull(containerClass.primaryConstructor) {
        "Repeatable annotation container has no constructor: $containerClass"
    }
}

private fun JvmBackendContext.wrapAnnotationEntriesInContainer(
    annotationClass: IrClass,
    containerConstructor: IrConstructor,
    entries: List<IrAnnotation>,
): IrAnnotation {
    val annotationType = annotationClass.typeWith()
    return IrAnnotationImpl.fromSymbolOwner(containerConstructor.parentAsClass.defaultType, containerConstructor.symbol).apply {
        arguments[0] = IrVarargImpl(
            UNDEFINED_OFFSET, UNDEFINED_OFFSET,
            irBuiltIns.arrayClass.typeWith(annotationType),
            annotationType,
            entries
        )
    }
}

private var IrClass.containerConstructor: IrConstructor? by irAttribute(copyByDefault = false)
