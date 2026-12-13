/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:Suppress("warnings")

package org.jetbrains.kotlin.plugin.sandbox.withcompanion

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.ClassKind.CLASS
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.impl.IrDelegatingConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrInstanceInitializerCallImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.getClass
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.FqName

/**
 * Fixes supertypes and primary constructor of companion objects to support adding additional super classes.
 */
class WithCompanionDeclarationTransformer(val context: IrPluginContext) : IrVisitorVoid() {
    companion object {
        private val ANNOTATION_FQN = FqName("org.jetbrains.kotlin.plugin.sandbox.WithCompanion")
    }

    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitClass(declaration: IrClass) {
        visitElement(declaration)

        val companionObject = declaration
            .takeIf { it.isCompanion }
            ?: return

        if ((companionObject.parent as? IrClass)?.hasAnnotation(ANNOTATION_FQN) != true) {
            return
        }

        val constructor = companionObject.declarations
            .filterIsInstance<IrConstructor>()
            .singleOrNull() ?: return

        val superClasses = companionObject.superTypes
            .mapNotNull(IrType::getClass)
            .filter { it != context.irBuiltIns.anyClass.owner } // Ignore 'Any' type.
            .filter { it.kind == CLASS }
            .distinct()

        check(superClasses.size <= 1) { "Multiple classes found: $superClasses" }

        val superClass = superClasses.singleOrNull()
            ?: context.irBuiltIns.anyClass.owner // Default back to 'Any' type.

        constructor.body = buildConstructorBody(constructor, companionObject, superClass)

        companionObject.superTypes = buildList {
            add(superClass.defaultType)
            addAll(companionObject.superTypes.filter { it.getClass()?.kind != CLASS })
        }
    }

    private fun buildConstructorBody(ctor: IrConstructor, klass: IrClass, superClass: IrClass): IrBody {
        val superConstructor = superClass.constructors
            .singleOrNull { c -> c.parameters.none { it.kind == Regular } }
            ?: error("Only super classes with zero-argument constructors are allowed")

        return context.irFactory.createBlockBody(
            ctor.startOffset, ctor.endOffset,
            listOf(
                IrDelegatingConstructorCallImpl(
                    ctor.startOffset, ctor.endOffset,
                    type = context.irBuiltIns.unitType,
                    symbol = superConstructor.symbol,
                    typeArgumentsCount = 0,
                ),
                IrInstanceInitializerCallImpl(
                    ctor.startOffset, ctor.endOffset,
                    classSymbol = klass.symbol,
                    type = context.irBuiltIns.unitType,
                )
            )
        )
    }
}
