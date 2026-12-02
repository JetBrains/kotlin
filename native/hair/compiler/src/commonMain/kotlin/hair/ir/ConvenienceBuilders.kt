package hair.ir

import hair.ir.Unwind
import hair.ir.nodes.*
import hair.sym.ArithmeticType
import hair.sym.HairClass
import hair.sym.HairType
import hair.sym.HairType.*
import hair.utils.ensuring

context(nodeBuilder: NodeBuilder)
fun ReturnVoid(control: Controlling?) = Return(control, UnitValue())

fun ControlBuilder.ReturnVoid() = Return(UnitValue())


context(nodeBuilder: NodeBuilder)
fun Const(type: ArithmeticType, value: Number) = Const(type.toHairType(), value)

context(nodeBuilder: NodeBuilder)
fun Const(type: HairType, value: Number) = when (type) {
    BYTE -> Const(value.toByte())
    SHORT -> Const(value.toShort())
    INT -> Const(value.toInt())
    LONG -> Const(value.toLong())
    FLOAT -> Const(value.toFloat())
    DOUBLE -> Const(value.toDouble())
    else -> error("Should not reach here $value (${value::class.simpleName})")
}

// FIXME make Unreachable value-numbered
fun ControlBuilder.unreachable() = at(session.unreachable)

fun ControlBuilder.IfExits(cond: Node): Pair<BlockExit, BlockExit> {
    val ifNode = If(cond)
    if (ifNode is Unreachable) return ifNode to ifNode
    ifNode as If
    val trueExit = TrueExit(ifNode)
    val falseExit = FalseExit(ifNode)
    return trueExit to falseExit
}

context(nodeBuilder: NodeBuilder)
fun Phi(block: Controlling, vararg inputs: ValueAndExit): Node = when (block) {
    is BlockEntry -> {
        val joinedValues = block.preds.map { exit ->
            if (exit is Unreachable) NoValue()
            else inputs.single { it.exit == exit }.value
        }.toTypedArray()
        Phi(block, *joinedValues)
    }
    else -> inputs.single().value
}

fun ControlBuilder.breakControlFlowWithUnreachable() {
    // terminate existing control flow with a block end
    Halt()
    // everythig that comes after is unreachable
    unreachable()
}

// CFG structures
typealias ExprBuilder = ControlBuilder.() -> Node

fun ControlBuilder.branch(
    cond: Node,
    trueInit: ControlBuilder.() -> Unit,
    falseInit: ControlBuilder.() -> Unit
) {
    val condBuilder: ExprBuilder = { cond }
    branch(listOf(
        condBuilder to { trueInit(); NoValue() },
        null to { falseInit(); NoValue() }
    ))
}

fun ControlBuilder.branch(branches: List<Pair<ExprBuilder?, ExprBuilder>>): Node {
    require(branches.isNotEmpty())

    // A non-exhaustive branching (the last branch is conditional) falls through without a value
    // when no condition holds, otherwise the false exit of the last condition would be left dangling.
    val fallThrough: ExprBuilder = { NoValue() }
    val allBranches = if (branches.last().first != null) branches + listOf(null to fallThrough) else branches

    val valuesAndExits = allBranches.map { [cond, body] ->
        if (cond == null) {
            val value = body()
            val exit = Goto()
            ValueAndExit(value, exit)
        } else {
            val [trueExit, falseExit] = IfExits(cond())

            BlockEntry(trueExit).ensuring { control == it }
            val value = body()
            val trueGoto = Goto()

            BlockEntry(falseExit).ensuring { control == it }

            ValueAndExit(value, trueGoto)
        }
    }

    // TODO maybe short-cut here to unreachable / NoValue()
    val merge = BlockEntry(*valuesAndExits.map { it.exit }.toTypedArray())
    val phi = Phi(merge, *valuesAndExits.toTypedArray())

    return phi
}

// FIXME cond should be a builder
fun ControlBuilder.whileLoop(cond: Node, body: ControlBuilder.() -> Unit) {
    val condBlock = BlockEntry(Goto(), null) as BlockEntry
    val [trueExit, falseExit] = IfExits(cond)

    BlockEntry(trueExit)
    body()
    condBlock.preds[1] = Goto()

    BlockEntry(falseExit)
}

typealias CatchBuilder = ControlBuilder.(Node) -> Node

fun ControlBuilder.tryCatch(
    tryBody: ExprBuilder,
    catches: List<Pair<HairClass, CatchBuilder>>,
): Node {
    val throwers = mutableListOf<Throwing>()

    val [tryExit, tryResult] = session.observingBuiltNodes(
        { if (it is Throwing) throwers += it },
        {
            val result = tryBody()
            Goto() to result
        }
    )

    val unwinds = mutableListOf<BlockExit>()
    if (catches.isNotEmpty()) {
        for (thrower in throwers) {
            if (thrower.unwind == null) {
                unwinds += Unwind(thrower)
            }
        }
    }

    if (unwinds.isNotEmpty()) {
        val handlerBlock = BlockEntry(*unwinds.toTypedArray()) as BlockEntry
        val exception = Catch(handlerBlock)

        // TOOD specially handle catch(Throwable)?
        val branches = catches.map { [catchType, catchBuilder] ->
            val cond: ExprBuilder = { IsInstanceOf(catchType)(exception) }
            val branchBuilder: ExprBuilder = { catchBuilder(exception) }
            cond to branchBuilder
        }
        val rethrow: ExprBuilder = {
            Throw(exception)
            NoValue()
        }

        val catchesResult = branch(branches + listOf(null to rethrow))
        val catchesExit = Goto()
        val merge = BlockEntry(tryExit, catchesExit)
        return Phi(merge, ValueAndExit(tryResult, tryExit), ValueAndExit(catchesResult, catchesExit))
    }

    // No handler (no catches, or nothing to catch): the try body flows straight through — resume after
    // its exit, so the block it ends has a successor.
    BlockEntry(tryExit)
    return tryResult
}
