/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrSymbolOwner
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.util.SymbolRemapper
import org.jetbrains.kotlin.ir.util.DeepCopyIrTreeWithSymbols
import java.util.IdentityHashMap

/**
 * The hand-written part of the generated [BirDeepCopier], which copies a subtree the way `deepCopyWithSymbols` copies IR.
 *
 * The declarations, loops and returnable blocks of the subtree are copied, and the references to them inside the copy
 * point to the copies. Other references are kept unless [remap] replaces them. Types that refer to a copied class
 * or type parameter refer to its copy; [typeRemapper] is applied to every type before that.
 * The IR elements of the copies get the attributes of the IR elements of the originals.
 */
abstract class BirDeepCopierBase(private val session: BirSession) {
    private val copies = IdentityHashMap<BirElementBase, BirElementBase>()
    private var hasClassifierCopies = false

    var typeRemapper: ((IrType) -> IrType)? = null

    protected abstract fun newInstance(element: BirElementBase): BirElementBase

    protected abstract fun copyFields(from: BirElementBase, to: BirElementBase)

    private val collector = object : BirVisitor() {
        override fun visitElement(element: BirElementBase) {
            if (element is BirSymbolOwner || element is BirLoop) {
                val copy = newInstance(element)
                copies[element] = copy
                if (element is BirClassifierSymbol) {
                    hasClassifierCopies = true
                    prefillClassifier(element, copy)
                }
            }
            element.acceptChildren(this)
        }
    }

    /**
     * Gives the copy of a class or of a type parameter the properties that its IR element is created from: a type that refers
     * to it may be copied before it, and such a type refers to the IR element.
     */
    private fun prefillClassifier(original: BirElementBase, copy: BirElementBase) {
        copy.initOffsets(original.startOffset, original.endOffset)
        when (original) {
            is BirClassImpl -> {
                copy as BirClassImpl
                copy.origin = original.origin
                copy.name = original.name
                copy.visibility = original.visibility
                copy.kind = original.kind
                copy.modality = original.modality
                copy.source = original.source
            }
            is BirTypeParameterImpl -> {
                copy as BirTypeParameterImpl
                copy.origin = original.origin
                copy.name = original.name
                copy.variance = original.variance
                copy.index = original.index
                copy.isReified = original.isReified
            }
            else -> {}
        }
    }

    /**
     * Makes the references to [original] in the copies refer to [replacement].
     */
    fun remap(original: BirSymbol, replacement: BirSymbol) {
        copies[original as BirElementBase] = replacement as BirElementBase
        if (original is BirClassifierSymbol) hasClassifierCopies = true
    }

    fun <T : BirElement> copy(element: T): T {
        collector.visitElement(element as BirElementBase)
        @Suppress("UNCHECKED_CAST")
        return copyChild(element) as T
    }

    protected fun copyChild(element: BirElementBase?): BirElementBase? {
        if (element == null) return null
        val isReferable = element is BirSymbolOwner || element is BirLoop
        val copy = (if (isReferable) copies[element] else null) ?: newInstance(element)
        copyFields(element, copy)
        if (isReferable) copy.markFilled()
        session.copyAttributes(copy, element)
        return copy
    }

    @Suppress("UNCHECKED_CAST")
    protected fun <T> ref(target: T): T = (copies[target as BirElementBase] ?: target) as T

    protected fun <T> refList(targets: List<T>): List<T> = if (targets.isEmpty()) targets else targets.map { ref(it) }

    protected fun remapType(type: IrType): IrType {
        val remapped = typeRemapper?.invoke(type) ?: type
        return if (hasClassifierCopies) remapClassifiers(remapped) else remapped
    }

    protected fun remapTypes(types: List<IrType>): List<IrType> = if (types.isEmpty()) types else types.map(::remapType)

    private fun remapClassifiers(type: IrType): IrType {
        if (type !is IrSimpleType) return type
        val twin = session.ir2Bir.twinOf(type.classifier.owner as IrElement)
        val copy = if (twin != null) copies[twin] else null
        var argumentsChanged = false
        val arguments = type.arguments.map { argument ->
            remapClassifiers(argument).also { if (it !== argument) argumentsChanged = true }
        }
        if (copy == null && !argumentsChanged) return type
        val classifier = if (copy != null) (session.bir2Ir.irFor(copy) as IrSymbolOwner).symbol as IrClassifierSymbol else type.classifier
        return IrSimpleTypeImpl(classifier, type.nullability, arguments, type.annotations)
    }

    private fun remapClassifiers(argument: IrTypeArgument): IrTypeArgument {
        if (argument !is IrTypeProjection) return argument
        val type = remapClassifiers(argument.type)
        return if (type === argument.type) argument else makeTypeProjection(type, argument.variance)
    }

    protected fun copyAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation> =
        if (annotations.isEmpty()) annotations
        else annotations.map { it.transform(DeepCopyIrTreeWithSymbols(SymbolRemapper.EMPTY), null) as IrAnnotation }
}
