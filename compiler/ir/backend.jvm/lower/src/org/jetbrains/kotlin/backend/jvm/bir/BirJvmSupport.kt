/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.util.defaultType

/**
 * What a lowering on BIR needs besides the tree: the IR backend context, whose caches and services stay keyed by IR,
 * and the session that maps between the two trees.
 */
class BirJvmContext(val irContext: JvmBackendContext) {
    val irBuiltIns: IrBuiltIns get() = irContext.irBuiltIns
    val keys = ArrayList<BirIndexKey<*>>()
    lateinit var session: BirSession

    fun bir(symbol: IrSimpleFunctionSymbol): BirSimpleFunction = session.birOf(symbol.owner) as BirSimpleFunction
    fun bir(symbol: IrClassSymbol): BirClass = session.birOf(symbol.owner) as BirClass
    fun bir(function: IrSimpleFunction): BirSimpleFunction = session.birOf(function) as BirSimpleFunction

    fun ir(function: BirFunction): IrFunction = session.irOf(function) as IrFunction
    fun ir(function: BirSimpleFunction): IrSimpleFunction = session.irOf(function) as IrSimpleFunction
    fun ir(irClass: BirClass): IrClass = session.irOf(irClass) as IrClass

    fun builder(startOffset: Int, endOffset: Int): BirBuilder = BirBuilder(session, irBuiltIns, startOffset, endOffset)
    fun builder(at: BirElement): BirBuilder = builder(at.startOffset, at.endOffset)
}

/**
 * A lowering that runs on the BIR tree of a file in place of the IR file lowering named [replaces].
 */
abstract class BirLoweringPhase(val context: BirJvmContext) {
    abstract val replaces: String

    abstract fun lower(file: BirFile)

    protected val session: BirSession get() = context.session

    protected inline fun <reified E : BirElement> key(noinline predicate: ((E) -> Boolean)? = null): BirIndexKey<E> =
        birIndexKey(replaces, predicate = predicate).also { context.keys += it }
}

val BirFunction.dispatchReceiverParameter: BirValueParameter?
    get() = parameters.firstOrNull { it.kind == IrParameterKind.DispatchReceiver }

/**
 * The argument for the dispatch receiver parameter of the callee, which is the first parameter if there is one.
 */
var BirFunctionAccessExpression.dispatchReceiver: BirExpression?
    get() = if (symbol.owner.dispatchReceiverParameter != null) arguments[0] else null
    set(value) {
        if (symbol.owner.dispatchReceiverParameter != null) {
            arguments[0] = value
        } else {
            require(value == null) { "The callee has no dispatch receiver parameter" }
        }
    }

val BirDeclaration.parentAsClass: BirClass
    get() = parent as? BirClass ?: error("Parent of the declaration is not a class")

val BirDeclaration.parentClassOrNull: BirClass?
    get() {
        var current: BirDeclarationParent = parent
        while (true) {
            when (current) {
                is BirClass -> return current
                is BirDeclaration -> current = current.parent
                else -> return null
            }
        }
    }

val BirClass.defaultType: IrSimpleType
    get() = (BirSession.current!!.irOf(this) as IrClass).defaultType

val BirClass.fields: List<BirField>
    get() = declarations.filterIsInstance<BirField>()

val BirClass.primaryConstructor: BirConstructor?
    get() = declarations.singleOrNull { it is BirConstructor && it.isPrimary } as BirConstructor?
