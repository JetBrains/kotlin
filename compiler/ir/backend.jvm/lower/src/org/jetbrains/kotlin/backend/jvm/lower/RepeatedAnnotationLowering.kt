/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.getExplicitContainerClassOrNull
import org.jetbrains.kotlin.backend.jvm.packRepeatedAnnotations
import org.jetbrains.kotlin.backend.jvm.saveContainerConstructor
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationBase
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.load.java.JvmAnnotationNames

/**
 * Encloses repeated annotations in a container annotation, generating a container class if needed.
 * See the [Repeatable annotations KEEP](https://github.com/Kotlin/KEEP/blob/master/proposals/repeatable-annotations.md).
 *
 * For example:
 *
 *     @Repeatable annotation class A
 *
 *     @A @A @A
 *     fun f() {}
 *
 * becomes
 *
 *     @Repeatable annotation class A {
 *         @kotlin.jvm.internal.RepeatableContainer
 *         annotation class Container(val value: Array<A>)
 *     }
 *
 *     @A.Container(value = [A(), A(), A()])
 *     fun f() {}
 */
internal class RepeatedAnnotationLowering(private val context: JvmBackendContext) : IrVisitorVoid(), FileLoweringPass {
    override fun lower(irFile: IrFile) {
        irFile.acceptVoid(this)
    }

    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitFile(declaration: IrFile) {
        declaration.annotations = context.packRepeatedAnnotations(declaration.annotations)
        super.visitFile(declaration)
    }

    override fun visitDeclaration(declaration: IrDeclarationBase) {
        declaration.annotations = context.packRepeatedAnnotations(declaration.annotations)
        super.visitDeclaration(declaration)
    }

    override fun visitClass(declaration: IrClass) {
        if (declaration.kind == ClassKind.ANNOTATION_CLASS) {
            val jvmRepeatable = declaration.getAnnotation(JvmAnnotationNames.REPEATABLE_ANNOTATION)
            if (jvmRepeatable != null) {
                // Capture the container constructor while it still exists. Malformed containers will be reported later at codegen,
                // and only if the annotation is actually repeated.
                getExplicitContainerClassOrNull(jvmRepeatable)
                    ?.takeIf { it.primaryConstructor != null }
                    ?.let(declaration::saveContainerConstructor)
            } else if (declaration.hasAnnotation(StandardNames.FqNames.repeatable)) {
                val containerClass = context.cachedDeclarations.getRepeatedAnnotationSyntheticContainer(declaration)
                declaration.declarations.add(containerClass)
                declaration.saveContainerConstructor(containerClass)
            }
        }
        super.visitClass(declaration)
    }
}
