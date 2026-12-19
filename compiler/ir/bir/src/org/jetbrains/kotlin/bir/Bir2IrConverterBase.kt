/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.copyAttributes
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrSymbolOwner
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrVariableImpl
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.symbols.impl.*
import org.jetbrains.kotlin.ir.util.patchDeclarationParents

/**
 * The hand-written part of the generated [Bir2IrFiller].
 *
 * An element converted from IR is written into the IR element it came from. A subtree that has not been changed
 * since the conversion is not visited: its IR subtree is still valid. A new element gets a new IR element.
 */
abstract class Bir2IrConverterBase(val session: BirSession) {
    private var currentParent: IrDeclarationParent? = null
    private var movedContext = false
    /** Whether only the signature of a declaration is written, see [writeHeader]. */
    @JvmField
    protected var headerOnly = false

    /** Whether unchanged subtrees are reused without a visit. */
    @JvmField
    var reuseUnchanged: Boolean = true

    @JvmField
    var writtenElements: Long = 0

    protected abstract fun fill(b: BirElementBase, ir: IrElement)

    /**
     * Writes the properties of the signature of a declaration outside the file that differ from those of its IR declaration,
     * which may be one that supports only some changes, such as a declaration of a dependency.
     */
    protected abstract fun syncExternal(b: BirElementBase, ir: IrElement)

    fun writeRoot(root: BirElementBase, changedExternals: List<BirDeclarationSupport>) {
        session.syncHeaders()
        val ir = root.sourceIr!!
        currentParent = ir as IrDeclarationParent
        movedContext = false
        if (!reuseUnchanged || root.flags and BirElementBase.SUBTREE_MODIFIED != 0) {
            root.flags = root.flags or BirElementBase.WRITTEN
            fill(root, ir)
        }
        // Declarations that are not in the tree but may be referenced or put into it later by an IR lowering.
        var i = 0
        while (i < session.earlyInstantiated.size) {
            writeDetached(session.earlyInstantiated[i++])
        }
        i = 0
        while (i < session.linkedIr.size) {
            val b = session.ir2Bir.twinOf(session.linkedIr[i++]) ?: continue
            if (b.flags and (BirElementBase.EXTERNAL or BirElementBase.SUBTREE_MODIFIED) == BirElementBase.SUBTREE_MODIFIED) writeDetached(b)
        }
        // Declarations added to a class outside the file.
        for (declaration in changedExternals) {
            if (declaration is BirClassImpl && declaration._declarations.lazySource == null) {
                currentParent = declaration.sourceIr as IrDeclarationParent
                movedContext = false
                for (index in 0 until declaration._declarations.rawSize) {
                    val member = declaration._declarations.rawAt(index)!!
                    if (member.flags and BirElementBase.EXTERNAL == 0 && member.treeParent === declaration) writeElement(member)
                }
            }
        }
        currentParent = null
    }

    private fun writeDetached(b: BirElementBase) {
        if (b.flags and BirElementBase.WRITTEN != 0 || b.treeParent != null || b !is BirDeclarationSupport) return
        val parent = try {
            b.parent
        } catch (_: IllegalStateException) {
            return
        }
        currentParent = irFor(parent as BirElementBase) as IrDeclarationParent
        movedContext = false
        writeElement(b)
    }

    protected fun write(parent: BirElementBase, child: BirElement?): IrElement? {
        if (child == null) return null
        child as BirElementBase
        // The slot is stale: the child has been moved to another parent.
        if (child.treeParent !== parent) return null
        return writeElement(child)
    }

    /**
     * Writes a child that is a declaration another declaration refers to, such as the accessor of a property:
     * the child may be held by its class as well, which is its parent then.
     */
    protected fun writeHeld(parent: BirElementBase, child: BirElement?): IrElement? {
        if (child == null) return null
        child as BirElementBase
        if (headerOnly || child.treeParent !== parent) return irFor(child)
        return writeElement(child)
    }

    protected fun writeList(parent: BirElementBase, children: BirChildList<*>, target: MutableList<IrElement?>) {
        if (headerOnly) {
            // The members of a class are only listed: each of them gets its own signature written when it changes.
            if (parent !is BirClass || children.lazySource != null) return
            val members = ArrayList<IrElement?>(children.rawSize)
            for (i in 0 until children.rawSize) {
                val child = children.rawAt(i)!!
                if (child.treeParent === parent) {
                    val ir = irFor(child)
                    if (child.flags and BirElementBase.EXTERNAL == 0) (ir as IrDeclaration).parent = parent.sourceIr as IrDeclarationParent
                    members.add(ir)
                }
            }
            if (target != members) {
                target.clear()
                target.addAll(members)
            }
            return
        }
        target.clear()
        for (i in 0 until children.rawSize) {
            val child = children.rawAt(i)
            if (child == null) {
                target.add(null)
            } else if (child.treeParent === parent) {
                target.add(writeElement(child))
            }
        }
    }

    protected fun writeNewList(parent: BirElementBase, children: BirChildList<*>): List<IrElement> {
        val size = children.rawSize
        if (size == 0) return emptyList()
        val result = ArrayList<IrElement>(size)
        for (i in 0 until size) {
            val child = children.rawAt(i)!!
            if (child.treeParent === parent) result.add(writeElement(child))
        }
        return result
    }

    protected fun symbol(target: BirSymbol): IrSymbol = (irFor(target as BirElementBase) as IrSymbolOwner).symbol

    protected fun symbolList(targets: List<BirSymbol>): List<IrSymbol> =
        if (targets.isEmpty()) emptyList() else targets.map(::symbol)

    /**
     * The IR element of [b], created if [b] is new. A created element is filled when the tree is converted back.
     */
    fun irFor(b: BirElementBase): IrElement {
        b.sourceIr?.let { return it }
        val ir = instantiate(b)
        b.sourceIr = ir
        session.attributeSources?.get(b)?.let { source -> ir.copyAttributes(source) }
        session.ir2Bir.linkCreated(ir, b)
        session.earlyInstantiated.add(b)
        b.flags = b.flags or BirElementBase.HAS_EARLY_IR
        if (b is BirDeclarationSupport) session.declarationChanged(b)
        return ir
    }

    /**
     * Writes the signature of [b] into its IR element: its own properties, its parameters and the list of its members.
     */
    internal fun writeHeader(b: BirDeclarationSupport) {
        val ir = irFor(b)
        b.flags = b.flags and BirElementBase.HEADER_STALE.inv()
        val savedParent = currentParent
        val savedHeaderOnly = headerOnly
        headerOnly = true
        try {
            if (b.flags and BirElementBase.EXTERNAL == 0 && ir is IrDeclaration) {
                val parent = if (b.treeParent != null || b.flags and BirElementBase.TRACKED == 0) b.parentOrNull else null
                if (parent != null) ir.parent = irFor(parent as BirElementBase) as IrDeclarationParent
            }
            if (ir is IrDeclarationParent) currentParent = ir
            if (b.flags and BirElementBase.EXTERNAL != 0) syncExternal(b, ir) else fill(b, ir)
        } finally {
            currentParent = savedParent
            headerOnly = savedHeaderOnly
        }
    }

    private fun writeElement(b: BirElementBase): IrElement {
        val flags = b.flags
        val existing = b.sourceIr
        if (flags and BirElementBase.WRITTEN != 0) return existing!!
        if (headerOnly) {
            val ir = existing ?: irFor(b)
            b.flags = b.flags and BirElementBase.HEADER_STALE.inv()
            if (flags and BirElementBase.EXTERNAL != 0) {
                syncExternal(b, ir)
                return ir
            }
            if (ir is IrDeclaration) currentParent?.let { ir.parent = it }
            fill(b, ir)
            return ir
        }
        if (reuseUnchanged && existing != null &&
            flags and (BirElementBase.TRACKED or BirElementBase.SUBTREE_MODIFIED) == BirElementBase.TRACKED
        ) {
            if (movedContext || flags and BirElementBase.MOVED != 0) {
                if (existing is IrDeclaration) existing.parent = currentParent!!
                if (existing !is IrDeclarationParent) existing.patchDeclarationParents(currentParent)
            }
            return existing
        }
        writtenElements++
        val savedParent = currentParent
        val savedMoved = movedContext
        if (existing == null || flags and (BirElementBase.MOVED or BirElementBase.TRACKED) != BirElementBase.TRACKED) movedContext = true
        val ir = existing ?: instantiate(b).also {
            b.sourceIr = it
            if (it is IrSymbolOwner || it is IrLoop) session.ir2Bir.linkCreated(it, b)
            session.attributeSources?.get(b)?.let { source -> it.copyAttributes(source) }
        }
        b.flags = b.flags or BirElementBase.WRITTEN
        if (ir is IrDeclaration) ir.parent = currentParent!!
        if (ir is IrDeclarationParent) {
            currentParent = ir
            movedContext = false
        }
        fill(b, ir)
        currentParent = savedParent
        movedContext = savedMoved
        return ir
    }

    private fun expression(child: BirElement?): IrExpression = writeElement(child as BirElementBase) as IrExpression

    private fun <S : IrSymbol> symbolOf(target: BirSymbol): S {
        @Suppress("UNCHECKED_CAST")
        return symbol(target) as S
    }

    /**
     * Creates the IR element for a new BIR element. Only properties that the IR constructor requires are passed;
     * the rest is set by [fill].
     */
    private fun instantiate(b: BirElementBase): IrElement {
        val start = b.startOffset
        val end = b.endOffset
        val factory = IrFactoryImpl
        return when (b) {
            is BirFunctionImpl -> factory.createSimpleFunction(
                start, end, b.origin, b.name, b.visibility, b.isInline, b.isExpect, null, b.modality, IrSimpleFunctionSymbolImpl(),
                b.isTailrec, b.isSuspend, b.isOperator, b.isInfix, b.isExternal, b.containerSource, b.isFakeOverride,
            )
            is BirConstructorImpl -> factory.createConstructor(
                start, end, b.origin, b.name, b.visibility, b.isInline, b.isExpect, null, IrConstructorSymbolImpl(), b.isPrimary,
                b.isExternal, b.containerSource,
            )
            is BirClassImpl -> factory.createClass(
                start, end, b.origin, b.name, b.visibility, IrClassSymbolImpl(), b.kind, b.modality, source = b.source,
            )
            is BirFieldImpl -> factory.createField(
                start, end, b.origin, b.name, b.visibility, IrFieldSymbolImpl(), b.type, b.isFinal, b.isStatic, b.isExternal,
            )
            is BirPropertyImpl -> factory.createProperty(
                start, end, b.origin, b.name, b.visibility, b.modality, IrPropertySymbolImpl(), b.isVar, b.isConst, b.isLateinit,
                b.isDelegated, b.isExternal, b.containerSource, b.isExpect, b.isFakeOverride,
            )
            is BirValueParameterImpl -> factory.createValueParameter(
                start, end, b.origin, b.kind, b.name, b.type, b.isAssignable, IrValueParameterSymbolImpl(), b.varargElementType,
                b.isCrossinline, b.isNoinline, b.isHidden,
            )
            is BirTypeParameterImpl -> factory.createTypeParameter(
                start, end, b.origin, b.name, IrTypeParameterSymbolImpl(), b.variance, b.index, b.isReified,
            )
            is BirVariableImpl -> IrVariableImpl(start, end, b.origin, IrVariableSymbolImpl(), b.name, b.type, b.isVar, b.isConst, b.isLateinit)
            is BirAnonymousInitializerImpl -> factory.createAnonymousInitializer(start, end, b.origin, IrAnonymousInitializerSymbolImpl(), b.isStatic)
            is BirEnumEntryImpl -> factory.createEnumEntry(start, end, b.origin, b.name, IrEnumEntrySymbolImpl())
            is BirBlockBodyImpl -> factory.createBlockBody(start, end)
            is BirExpressionBodyImpl -> factory.createExpressionBody(start, end, expression(b._expression))
            is BirSyntheticBodyImpl -> IrSyntheticBodyImpl(start, end, b.kind)
            is BirCallImpl -> IrCallImpl(start, end, b.type, symbolOf(b.symbol), 0, b.origin, b.superQualifierSymbol?.let { symbolOf(it) })
            is BirConstructorCallImpl ->
                IrConstructorCallImpl(start, end, b.type, symbolOf(b.symbol), 0, b.constructorTypeArgumentsCount, b.origin, b.source)
            is BirDelegatingConstructorCallImpl -> IrDelegatingConstructorCallImpl(start, end, b.type, symbolOf(b.symbol), 0, b.origin)
            is BirEnumConstructorCallImpl -> IrEnumConstructorCallImpl(start, end, b.type, symbolOf(b.symbol), 0, b.origin)
            is BirGetValueImpl -> IrGetValueImpl(start, end, b.type, symbolOf(b.symbol), b.origin)
            is BirSetValueImpl -> IrSetValueImpl(start, end, b.type, symbolOf(b.symbol), expression(b._value), b.origin)
            is BirGetFieldImpl -> IrGetFieldImpl(start, end, symbolOf(b.symbol), b.type, b.origin, b.superQualifierSymbol?.let { symbolOf(it) })
            is BirSetFieldImpl -> IrSetFieldImpl(start, end, symbolOf(b.symbol), b.type, b.origin, b.superQualifierSymbol?.let { symbolOf(it) })
            is BirGetObjectValueImpl -> IrGetObjectValueImpl(start, end, b.type, symbolOf(b.symbol))
            is BirGetEnumValueImpl -> IrGetEnumValueImpl(start, end, b.type, symbolOf(b.symbol))
            is BirConstImpl -> newConst(b)
            is BirBlockImpl -> IrBlockImpl(start, end, b.type, b.origin)
            is BirCompositeImpl -> IrCompositeImpl(start, end, b.type, b.origin)
            is BirReturnableBlockImpl -> IrReturnableBlockImpl(start, end, b.type, IrReturnableBlockSymbolImpl(), b.origin)
            is BirReturnImpl -> IrReturnImpl(start, end, b.type, symbolOf(b.returnTargetSymbol), expression(b._value))
            is BirThrowImpl -> IrThrowImpl(start, end, b.type, expression(b._value))
            is BirWhenImpl -> IrWhenImpl(start, end, b.type, b.origin)
            is BirElseBranchImpl -> IrElseBranchImpl(start, end, expression(b._condition), expression(b._result))
            is BirBranchImpl -> IrBranchImpl(start, end, expression(b._condition), expression(b._result))
            is BirTypeOperatorCallImpl -> IrTypeOperatorCallImpl(start, end, b.type, b.operator, b.typeOperand, expression(b._argument))
            is BirStringConcatenationImpl -> IrStringConcatenationImpl(start, end, b.type)
            is BirVarargImpl -> IrVarargImpl(start, end, b.type, b.varargElementType)
            is BirSpreadElementImpl -> IrSpreadElementImpl(start, end, expression(b._expression))
            is BirWhileLoopImpl -> IrWhileLoopImpl(start, end, b.type, b.origin)
            is BirDoWhileLoopImpl -> IrDoWhileLoopImpl(start, end, b.type, b.origin)
            is BirBreakImpl -> IrBreakImpl(start, end, b.type, irFor(b.loop as BirElementBase) as IrLoop)
            is BirContinueImpl -> IrContinueImpl(start, end, b.type, irFor(b.loop as BirElementBase) as IrLoop)
            is BirTryImpl -> IrTryImpl(start, end, b.type)
            is BirCatchImpl -> IrCatchImpl(start, end, writeElement(b._catchParameter as BirElementBase) as IrVariable)
            is BirGetClassImpl -> IrGetClassImpl(start, end, b.type, expression(b._argument))
            is BirClassReferenceImpl -> IrClassReferenceImpl(start, end, b.type, symbolOf(b.symbol), b.classType)
            is BirRawFunctionReferenceImpl -> IrRawFunctionReferenceImpl(start, end, b.type, symbolOf(b.symbol))
            is BirFunctionReferenceImpl ->
                IrFunctionReferenceImpl(start, end, b.type, symbolOf(b.symbol), 0, b.reflectionTarget?.let { symbolOf(it) }, b.origin)
            is BirInstanceInitializerCallImpl -> IrInstanceInitializerCallImpl(start, end, symbolOf(b.classSymbol), b.type)
            is BirRichFunctionReferenceImpl -> IrRichFunctionReferenceImpl(
                start, end, b.type, b.reflectionTargetSymbol?.let { symbolOf(it) }, symbolOf(b.overriddenFunctionSymbol),
                writeElement(b._invokeFunction as BirElementBase) as IrSimpleFunction, b.origin,
            )
            is BirRichPropertyReferenceImpl -> IrRichPropertyReferenceImpl(
                start, end, b.type, b.reflectionTargetSymbol?.let { symbolOf(it) },
                writeElement(b._getterFunction as BirElementBase) as IrSimpleFunction,
                b._setterFunction?.let { writeElement(it as BirElementBase) as IrSimpleFunction }, b.origin,
            )
            is BirFunctionExpressionImpl ->
                IrFunctionExpressionImpl(start, end, b.type, writeElement(b._function as BirElementBase) as IrSimpleFunction, b.origin)
            is BirPropertyReferenceImpl -> IrPropertyReferenceImpl(
                start, end, b.type, symbolOf(b.symbol), 0, b.field?.let { symbolOf(it) }, b.getter?.let { symbolOf(it) },
                b.setter?.let { symbolOf(it) }, b.origin,
            )
            is BirErrorExpressionImpl -> IrErrorExpressionImpl(start, end, b.type, b.description)
            else -> error("Creating an IR element for ${b::class.java.simpleName} is not supported")
        }
    }

    private fun newConst(b: BirConstImpl): IrConst {
        val start = b.startOffset
        val end = b.endOffset
        val type = b.type
        return when (b.kind) {
            IrConstKind.Null -> IrConstImpl.constNull(start, end, type)
            IrConstKind.Boolean -> IrConstImpl.boolean(start, end, type, b.value as Boolean)
            IrConstKind.Char -> IrConstImpl.char(start, end, type, b.value as Char)
            IrConstKind.Byte -> IrConstImpl.byte(start, end, type, b.value as Byte)
            IrConstKind.Short -> IrConstImpl.short(start, end, type, b.value as Short)
            IrConstKind.Int -> IrConstImpl.int(start, end, type, b.value as Int)
            IrConstKind.Long -> IrConstImpl.long(start, end, type, b.value as Long)
            IrConstKind.String -> IrConstImpl.string(start, end, type, b.value as String)
            IrConstKind.Float -> IrConstImpl.float(start, end, type, b.value as Float)
            IrConstKind.Double -> IrConstImpl.double(start, end, type, b.value as Double)
        }
    }
}
