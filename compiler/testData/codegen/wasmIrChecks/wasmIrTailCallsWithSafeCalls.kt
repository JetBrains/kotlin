// TARGET_BACKEND: WASM
// ENABLE_TAIL_CALLS
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.4
// ^ `-Xwasm-enable-tail-calls` was introduced in 2.5

// Calls in tail position inside safe calls, elvis expressions and `when` with a nullable subject
// must be emitted as `return_call`: WasmSafeCallChainFoldingLowering wraps such calls into `return@L <call>`
// of a returnable block, which is a tail position when the block itself is in tail position.
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=safeCallTail
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=safeCallChainTail
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=elvisTail
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=whenSubjectTail

class Payload(val value: Int)

class Node(val payload: Payload?, val next: Node?)

fun Node.callee(): Node? = next
fun calleeInt(): Int = 2

fun safeCallTail(n: Node?): Node? = n?.callee()

fun safeCallChainTail(n: Node?): Node? = n?.next?.callee()

fun elvisTail(n: Node): Int = n.payload?.value ?: calleeInt()

fun whenSubjectTail(n: Node): Node? = when (val next = n.next) {
    null -> null
    else -> next.callee()
}

fun box(): String {
    val last = Node(Payload(5), null)
    val middle = Node(null, last)
    val n = Node(null, middle)
    if (safeCallTail(n) !== middle) return "FAIL1"
    if (safeCallTail(null) != null) return "FAIL2"
    if (safeCallChainTail(n) !== last) return "FAIL3"
    if (elvisTail(n) != 2) return "FAIL4"
    if (elvisTail(last) != 5) return "FAIL5"
    if (whenSubjectTail(n) !== last) return "FAIL6"
    if (whenSubjectTail(last) != null) return "FAIL7"
    return "OK"
}
