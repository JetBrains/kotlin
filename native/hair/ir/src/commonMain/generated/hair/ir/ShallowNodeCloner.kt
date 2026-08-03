/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package hair.ir

import hair.ir.nodes.*

class ShallowNodeCloner(val nodeBuilder: NodeBuilder) : NodeVisitor<Node>() {
    override fun visitNode(node: Node): Node = error("Should not reach here $node")

    override fun visitUse(node: Use): Use = context(nodeBuilder, NoControlFlowBuilder) { Use(null, null) } as Use

    override fun visitNoValue(node: NoValue): NoValue = context(nodeBuilder, NoControlFlowBuilder) { NoValue() }

    override fun visitUnitValue(node: UnitValue): UnitValue = context(nodeBuilder, NoControlFlowBuilder) { UnitValue() }

    override fun visitGlobalInit(node: GlobalInit): GlobalInit = context(nodeBuilder, NoControlFlowBuilder) { GlobalInit(node.initRoutine)(null) } as GlobalInit

    override fun visitThreadLocalInit(node: ThreadLocalInit): ThreadLocalInit = context(nodeBuilder, NoControlFlowBuilder) { ThreadLocalInit(node.initRoutine)(null) } as ThreadLocalInit

    override fun visitStandaloneThreadLocalInit(node: StandaloneThreadLocalInit): StandaloneThreadLocalInit = context(nodeBuilder, NoControlFlowBuilder) { StandaloneThreadLocalInit(node.initRoutine)(null) } as StandaloneThreadLocalInit

    override fun visitUnreachable(node: Unreachable): Unreachable = context(nodeBuilder, NoControlFlowBuilder) { Unreachable() }

    override fun visitBlockEntry(node: BlockEntry): BlockEntry = context(nodeBuilder, NoControlFlowBuilder) { BlockEntry(*Array(node.preds.size) { null }) } as BlockEntry

    override fun visitHalt(node: Halt): Halt = context(nodeBuilder, NoControlFlowBuilder) { Halt(null) } as Halt

    override fun visitReturn(node: Return): Return = context(nodeBuilder, NoControlFlowBuilder) { Return(null, null) } as Return

    override fun visitGoto(node: Goto): Goto = context(nodeBuilder, NoControlFlowBuilder) { Goto(null) } as Goto

    override fun visitIf(node: If): If = context(nodeBuilder, NoControlFlowBuilder) { If(null, null) } as If

    override fun visitTrueExit(node: TrueExit): TrueExit = context(nodeBuilder, NoControlFlowBuilder) { TrueExit(null) } as TrueExit

    override fun visitFalseExit(node: FalseExit): FalseExit = context(nodeBuilder, NoControlFlowBuilder) { FalseExit(null) } as FalseExit

    override fun visitThrow(node: Throw): Throw = context(nodeBuilder, NoControlFlowBuilder) { Throw(null, null) } as Throw

    override fun visitUnwind(node: Unwind): Unwind = context(nodeBuilder, NoControlFlowBuilder) { Unwind(null) } as Unwind

    override fun visitReadVar(node: ReadVar): ReadVar = context(nodeBuilder, NoControlFlowBuilder) { ReadVar(node.variable)(null) } as ReadVar

    override fun visitAssignVar(node: AssignVar): AssignVar = context(nodeBuilder, NoControlFlowBuilder) { AssignVar(node.variable)(null, null) } as AssignVar

    override fun visitPhi(node: Phi): Phi = context(nodeBuilder, NoControlFlowBuilder) { Phi(null, *Array(node.joinedValues.size) { null }) } as Phi

    override fun visitPhiPlaceholder(node: PhiPlaceholder): PhiPlaceholder = context(nodeBuilder, NoControlFlowBuilder) { PhiPlaceholder(node.origin)(null, *Array(node.joinedValues.size) { null }) } as PhiPlaceholder

    override fun visitParam(node: Param): Param = context(nodeBuilder, NoControlFlowBuilder) { Param(node.index) }

    override fun visitCatch(node: Catch): Catch = context(nodeBuilder, NoControlFlowBuilder) { Catch(null) } as Catch

    override fun visitConst(node: Const): Const = context(nodeBuilder, NoControlFlowBuilder) { Const(node.value) }

    override fun visitNull(node: Null): Null = context(nodeBuilder, NoControlFlowBuilder) { Null() }

    override fun visitTrue(node: True): True = context(nodeBuilder, NoControlFlowBuilder) { True() }

    override fun visitFalse(node: False): False = context(nodeBuilder, NoControlFlowBuilder) { False() }

    override fun visitAdd(node: Add): Add = context(nodeBuilder, NoControlFlowBuilder) { Add(node.opType)(null, null) } as Add

    override fun visitSub(node: Sub): Sub = context(nodeBuilder, NoControlFlowBuilder) { Sub(node.opType)(null, null) } as Sub

    override fun visitMul(node: Mul): Mul = context(nodeBuilder, NoControlFlowBuilder) { Mul(node.opType)(null, null) } as Mul

    override fun visitDiv(node: Div): Div = context(nodeBuilder, NoControlFlowBuilder) { Div(node.opType)(null, null) } as Div

    override fun visitRem(node: Rem): Rem = context(nodeBuilder, NoControlFlowBuilder) { Rem(node.opType)(null, null) } as Rem

    override fun visitNeg(node: Neg): Neg = context(nodeBuilder, NoControlFlowBuilder) { Neg(null) } as Neg

    override fun visitAnd(node: And): And = context(nodeBuilder, NoControlFlowBuilder) { And(node.opType)(null, null) } as And

    override fun visitOr(node: Or): Or = context(nodeBuilder, NoControlFlowBuilder) { Or(node.opType)(null, null) } as Or

    override fun visitXor(node: Xor): Xor = context(nodeBuilder, NoControlFlowBuilder) { Xor(node.opType)(null, null) } as Xor

    override fun visitShl(node: Shl): Shl = context(nodeBuilder, NoControlFlowBuilder) { Shl(node.opType)(null, null) } as Shl

    override fun visitShr(node: Shr): Shr = context(nodeBuilder, NoControlFlowBuilder) { Shr(node.opType)(null, null) } as Shr

    override fun visitUshr(node: Ushr): Ushr = context(nodeBuilder, NoControlFlowBuilder) { Ushr(node.opType)(null, null) } as Ushr

    override fun visitInv(node: Inv): Inv = context(nodeBuilder, NoControlFlowBuilder) { Inv(null) } as Inv

    override fun visitCmp(node: Cmp): Cmp = context(nodeBuilder, NoControlFlowBuilder) { Cmp(node.type, node.op)(null, null) } as Cmp

    override fun visitNot(node: Not): Not = context(nodeBuilder, NoControlFlowBuilder) { Not(null) } as Not

    override fun visitSignExtend(node: SignExtend): SignExtend = context(nodeBuilder, NoControlFlowBuilder) { SignExtend(node.targetType)(null) } as SignExtend

    override fun visitZeroExtend(node: ZeroExtend): ZeroExtend = context(nodeBuilder, NoControlFlowBuilder) { ZeroExtend(node.targetType)(null) } as ZeroExtend

    override fun visitTruncate(node: Truncate): Truncate = context(nodeBuilder, NoControlFlowBuilder) { Truncate(node.targetType)(null) } as Truncate

    override fun visitReinterpret(node: Reinterpret): Reinterpret = context(nodeBuilder, NoControlFlowBuilder) { Reinterpret(node.targetType)(null) } as Reinterpret

    override fun visitNew(node: New): New = context(nodeBuilder, NoControlFlowBuilder) { New(node.objectType)(null) } as New

    override fun visitNewArray(node: NewArray): NewArray = context(nodeBuilder, NoControlFlowBuilder) { NewArray(node.elementType)(null, null) } as NewArray

    override fun visitIsInstanceOf(node: IsInstanceOf): IsInstanceOf = context(nodeBuilder, NoControlFlowBuilder) { IsInstanceOf(node.targetType)(null) } as IsInstanceOf

    override fun visitCheckCast(node: CheckCast): CheckCast = context(nodeBuilder, NoControlFlowBuilder) { CheckCast(node.targetType)(null, null) } as CheckCast

    override fun visitTypeInfo(node: TypeInfo): TypeInfo = context(nodeBuilder, NoControlFlowBuilder) { TypeInfo(null) } as TypeInfo

    override fun visitConstTypeInfo(node: ConstTypeInfo): ConstTypeInfo = context(nodeBuilder, NoControlFlowBuilder) { ConstTypeInfo(node.type) }

    override fun visitArraySize(node: ArraySize): ArraySize = context(nodeBuilder, NoControlFlowBuilder) { ArraySize(null) } as ArraySize

    override fun visitArrayIndexCheck(node: ArrayIndexCheck): ArrayIndexCheck = context(nodeBuilder, NoControlFlowBuilder) { ArrayIndexCheck(null, null, null) } as ArrayIndexCheck

    override fun visitLoad(node: Load): Load = context(nodeBuilder, NoControlFlowBuilder) { Load(node.type)(null, null) } as Load

    override fun visitStore(node: Store): Store = context(nodeBuilder, NoControlFlowBuilder) { Store(node.type)(null, null, null) } as Store

    override fun visitLoadField(node: LoadField): LoadField = context(nodeBuilder, NoControlFlowBuilder) { LoadField(node.field)(null, null) } as LoadField

    override fun visitStoreField(node: StoreField): StoreField = context(nodeBuilder, NoControlFlowBuilder) { StoreField(node.field)(null, null, null) } as StoreField

    override fun visitLoadGlobal(node: LoadGlobal): LoadGlobal = context(nodeBuilder, NoControlFlowBuilder) { LoadGlobal(node.field)(null) } as LoadGlobal

    override fun visitStoreGlobal(node: StoreGlobal): StoreGlobal = context(nodeBuilder, NoControlFlowBuilder) { StoreGlobal(node.field)(null, null) } as StoreGlobal

    override fun visitLoadArrayElement(node: LoadArrayElement): LoadArrayElement = context(nodeBuilder, NoControlFlowBuilder) { LoadArrayElement(node.elementType)(null, null, null) } as LoadArrayElement

    override fun visitStoreArrayElement(node: StoreArrayElement): StoreArrayElement = context(nodeBuilder, NoControlFlowBuilder) { StoreArrayElement(node.elementType)(null, null, null, null) } as StoreArrayElement

    override fun visitInvokeStatic(node: InvokeStatic): InvokeStatic = context(nodeBuilder, NoControlFlowBuilder) { InvokeStatic(node.function)(null, *Array(node.callArgs.size) { null }) } as InvokeStatic

    override fun visitInvokeVirtual(node: InvokeVirtual): InvokeVirtual = context(nodeBuilder, NoControlFlowBuilder) { InvokeVirtual(node.function)(null, *Array(node.callArgs.size) { null }) } as InvokeVirtual

}

