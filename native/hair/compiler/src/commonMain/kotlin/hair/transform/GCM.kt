package hair.transform

import hair.graph.*
import hair.ir.Session
import hair.ir.*
import hair.ir.nodes.*
import hair.utils.*

// FIXME beware that GCM can be invalidated!!!!!!!!!!

class GCMResult(val blocks: Map<Node, BlockEntry>) {
    fun block(n: Node): BlockEntry = blocks[n] ?: error("No block computed for $n")

    val linearOrderCache = mutableMapOf<BlockEntry, List<Node>>()
    fun linearOrder(b: BlockEntry) = linearOrderCache.getOrPut(b) { linearize(b) }

    fun pos(node: Node): Controlling {
        val block = block(node)
        val order = linearOrder(block)
        // TODO do better
        var lastControl: Controlling? = null
        for (n in order) {
            // Don't anchor to dead nodes
            // FIXME this is a workaround for Lower's GCM problems
            if (n is Controlling && n.inGraph) lastControl = n
            if (n == node) return lastControl!!
        }
        error("Should not reach here")
    }
}

context(gcm: GCMResult)
fun pos(n: Node): Controlling = gcm.pos(n)

// FIXME make thread-safe
private val activeGCM = mutableMapOf<Session, GCMResult>()

/**
 * Runs [action] with the GCM of this session, computing it unless an enclosing [withGCM] already did.
 *
 * GCM is an analysis: it opens no modification scope. Edits made by [action] are not reflected in the result.
 */
fun <T> Session.withGCM(action: context(GCMResult) () -> T): T {
    // TODO require no dad nodes
    val existingGcmResult = activeGCM[this]
    return if (existingGcmResult != null) {
        context(existingGcmResult) { action() }
    } else {
        val gcmResult = performGCM(this)
        activeGCM[this] = gcmResult
        try {
            context(gcmResult) { action() }
        } finally {
            activeGCM.remove(this)
        }
    }
}

fun performGCM(session: Session): GCMResult {
    // 1. Find the CFG dominator tree, and annotate basic blocks with the dominator tree depth.
    val cfg = session.cfg()
    val dominators = Dominators.sfda(cfg)
    val domDepth = run {
        val result = mutableMapOf<ControlFlow, Int>(session.entry to 0)
        for (block in dfs(dominators.tree)) {
            result[block] = result[dominators.idom(block)]!! + 1
        }
        result.asTotalMap()
    }
    // 2. Find loops and compute loop nesting depth for each basic block.
    // TODO loop nesting
    // 3, Schedule (select basic blocks for) all instructions early, based on existing control and data dependence.
    //    We place instructions in the first block where they are dominated by their inputs.
    //    This schedule has a lot of speculative code, with extremely long live ranges.
//    val blockOfNodeCache = mutableMapOf<Node, Block>()
//    fun block(n: ControlFlow) = blockOfNodeCache.getOrPut(n) { n.block }

    val early = mutableMapOf<Node, BlockEntry>()
    // TODO generalize pinned nodes
    for (n in session.allNodes<ControlFlow>()) {
        if (n is Unreachable) continue
        early[n] = n.block
    }
    for (n in session.allNodes<Phi>()) {
        early[n] = n.block
    }
    fun scheduleEarly(n: Node) {
        if (n in early) return
        early[n] = session.entry
        for (arg in n.args.filterNotNull()) {
            scheduleEarly(arg)
            // FIXME a lot of !!
            if (domDepth[early[n]!!] < domDepth[early[arg]!!]) {
                early[n] = early[arg]!!
            }
        }
    }
    for (n in session.allNodes<ControlFlow>()) {
        for (arg in n.args.filterNotNull()) {
            scheduleEarly(arg)
        }
    }
    for (n in session.allNodes<Phi>()) {
        for (arg in n.args.filterNotNull()) {
            scheduleEarly(arg)
        }
    }
    val late = mutableMapOf<Node, BlockEntry?>()
    for (n in session.allNodes<ControlFlow>()) {
        if (n is Unreachable) continue
        late[n] = n.block
    }
    for (n in session.allNodes<Phi>()) {
        late[n] = n.block
    }
    // 4. Schedule all instructions late. We place instructions in the last block where they dominate all their uses.
    fun scheduleLate(n: Node) {
        if (n in late) return

        var lca: BlockEntry? = null
        for (use in n.uses) {
            scheduleLate(use) // FIXME this brakes on Placeholder nodes creating data-flow cycles
            val useBlocks = when (use) {
                is Phi -> if (use.block == n) {
                    listOf(use.block)
                } else {
                    use.valuesAtExits
                        .filter { it.value == n }
                        .filter { it.exit !is Unreachable } // FIXME should be killed by GCM or normalizations earlier?
                        .map { it.exit.block }
                }
                else -> listOf(late[use])
            }
            for (useBlock in useBlocks) {
                if (lca == null) {
                    lca = useBlock
                } else if (useBlock != null) {
                    lca = dominators.common(lca, useBlock)
                }
            }
        }

        late[n] = lca
    }
    for (n in session.allNodes()) {
        scheduleLate(n)
    }
    // 5. Between the early schedule and the late schedule we have a safe range to place computations.
    //    We choose the block that is in the shallowest loop nest possible, and then is as control dependent as possible

    // FIXME kill dead nodes earlier?
    val bestBlock = session.allNodes().filter { it !is Unreachable }.filter { it is ControlFlow || it.uses.isNotEmpty() }.associateWith {
        // TODO move out of loops etc.
        late[it] ?: early[it]!!
    }
    return GCMResult(bestBlock)
}

fun GCMResult.linearize(block: BlockEntry): List<Node> {

    val blockNodes = blocks.entries.filter { it.value == block }.map { it.key }
    val blockEnd = block.blockEnd

    // TODO optimize
    val graph = object : DiGraph<Node> {
        // BlockEntry and Phi inputs come along incoming CFG edges, so they are not intra-block dependencies
        // (otherwise a back edge or a loop-carried value originating in the same block forms a cycle).
        private fun isIntraBlockDep(arg: Node, use: Node): Boolean = when (use) {
            is BlockEntry -> false
            is Phi -> arg == use.block
            else -> true
        }

        override fun preds(n: Node): Sequence<Node> {
            return n.args.asSequence().filterNotNull().filter { it !is Unreachable && block(it) == block && isIntraBlockDep(it, n) }
        }

        override fun succs(n: Node): Sequence<Node> {
            val usesInBlock = n.uses.filter { block(it) == block && isIntraBlockDep(n, it) }
            if (n == blockEnd) {
                return usesInBlock
            }
            require(block(blockEnd) == block)
            return usesInBlock + sequenceOf(blockEnd)
        }
    }

    val roots = mutableListOf<Node>()
    for (n in blockNodes) {
        if (graph.preds(n).count() == 0) {
            roots += n
        }
    }

    val postOrder = postOrder(graph, roots)

    val topSort = postOrder.toList().reversed()

    return topSort
}
