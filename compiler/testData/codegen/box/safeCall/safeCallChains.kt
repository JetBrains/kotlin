fun Any?.nullableHashCode(): Int =
    if (this === null) 0 else this.hashCode()

fun nullableCallChain(arg: Any?): Int? =
    arg?.hashCode()?.dec()?.inc()

fun nullableCallChainWithElvis(arg: Any?): Int =
    arg?.hashCode()?.dec()?.inc() ?: 42

class Box(val value: Int, val next: Box) {
    fun intOrNull(): Int? = value
}

fun Int.consume() { }

fun stmtChain(b: Box?) { b?.next?.value?.consume() }

fun stmtChainDiscard(b: Box?) { b?.next?.value?.inc() }

fun stmtChainNullable(b: Box?) { b?.intOrNull()?.inc()?.consume() }

class Box2(val value: Int)

fun chainOverChain(a: Box2?): Int? = (a?.value ?: 0).inc()

fun chainOverChain2(a: Box2?): Int? = (a?.value ?: 0)?.inc()

fun chainWithNullTermination(a: Int?): Int? = a?.inc() ?: null

class Node(val value: Int, val next: Node?)

fun elvisChainOverSafeCalls(a: Node?, b: Node?): Int =
    a?.next?.value ?: b?.value ?: -1

fun safeCallOnElvisResult(a: Node?, fallback: Int?): Int? =
    (a?.value ?: fallback)?.inc()

fun chainedLetWithPrimitives(a: Node?): Int =
    a?.let { it.value }?.let { it.inc() }?.let { it * 2 } ?: 0

fun letWithElvisInsideLambda(a: Node?, b: Node?): Int? =
    a?.next?.let { node -> node.value + (b?.value ?: 0) }

fun elvisWithSafeCallRhs(a: Node?, b: Node?): Int =
    a?.value ?: b?.next?.value?.inc() ?: 100

fun safeCallAfterElvisOfReceivers(a: Node?, b: Node?): Int? =
    ((a?.next ?: b)?.value)?.inc()

fun elvisOfTwoChainsWithLet(a: Node?, b: Node?): Int =
    (a?.value?.let { it.dec() } ?: b?.value?.let { it.inc() }) ?: 0

fun box(): String {
    val n1 = Node(1, null)
    val n2 = Node(2, Node(3, null))

    if (chainOverChain(Box2(42)) != 43) return "Fail chainOverChain"
    if (chainOverChain2(Box2(42)) != 43) return "Fail chainOverChain2"
    if (chainWithNullTermination(42) != 43) return "Fail chainWithNullTermination"
    if (chainWithNullTermination(null) != null) return "Fail chainWithNullTermination"
    if (nullableCallChain(null) != null) return "Fail nullableCallChain"
    if (nullableCallChainWithElvis(null) != 42) return "Fail nullableCallChainWithElvis"
    if (elvisChainOverSafeCalls(n2, null) != 3) return "Fail elvisChainOverSafeCalls, first chain"
    if (elvisChainOverSafeCalls(n1, null) != -1) return "Fail elvisChainOverSafeCalls, both chains null"
    if (elvisChainOverSafeCalls(null, n1) != 1) return "Fail elvisChainOverSafeCalls, second chain"
    if (elvisChainOverSafeCalls(null, null) != -1) return "Fail elvisChainOverSafeCalls, both null"
    if (safeCallOnElvisResult(n1, null) != 2) return "Fail safeCallOnElvisResult, left operand"
    if (safeCallOnElvisResult(null, 5) != 6) return "Fail safeCallOnElvisResult, right operand"
    if (safeCallOnElvisResult(null, null) != null) return "Fail safeCallOnElvisResult, both null"
    if (chainedLetWithPrimitives(n1) != 4) return "Fail chainedLetWithPrimitives, non-null"
    if (chainedLetWithPrimitives(null) != 0) return "Fail chainedLetWithPrimitives, null"
    if (letWithElvisInsideLambda(n2, null) != 3) return "Fail letWithElvisInsideLambda, no fallback"
    if (letWithElvisInsideLambda(n2, n1) != 4) return "Fail letWithElvisInsideLambda, with fallback"
    if (letWithElvisInsideLambda(null, n1) != null) return "Fail letWithElvisInsideLambda, null receiver"
    if (elvisWithSafeCallRhs(n1, n2) != 1) return "Fail elvisWithSafeCallRhs, left operand"
    if (elvisWithSafeCallRhs(null, n2) != 4) return "Fail elvisWithSafeCallRhs, safe call on RHS"
    if (elvisWithSafeCallRhs(null, n1) != 100) return "Fail elvisWithSafeCallRhs, default"
    if (safeCallAfterElvisOfReceivers(n2, n1) != 4) return "Fail safeCallAfterElvisOfReceivers, left receiver"
    if (safeCallAfterElvisOfReceivers(n1, n2) != 3) return "Fail safeCallAfterElvisOfReceivers, right receiver"
    if (safeCallAfterElvisOfReceivers(n1, null) != null) return "Fail safeCallAfterElvisOfReceivers, both null"
    if (elvisOfTwoChainsWithLet(n2, null) != 1) return "Fail elvisOfTwoChainsWithLet, left chain"
    if (elvisOfTwoChainsWithLet(null, n1) != 2) return "Fail elvisOfTwoChainsWithLet, right chain"
    if (elvisOfTwoChainsWithLet(null, null) != 0) return "Fail elvisOfTwoChainsWithLet, both null"
    stmtChain(null)
    stmtChainDiscard(null)
    stmtChainNullable(null)
    return "OK"
}
