// TARGET_BACKEND: WASM
// ENABLE_TAIL_CALLS
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: Wasm-JS:2.4
// ^ `-Xwasm-enable-tail-calls` was introduced in 2.5

// `return_call` requires the callee's results to be subtypes of the caller's results, not equal to them.
// Kotlin class types are references to the structs of their runtime classes, and the struct of a class is a subtype
// of the struct of its superclass (interfaces are represented by `Any`).

// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=sameType
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=anyFromString
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=charSequenceFromString
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=baseFromDerived
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=baseFromGrandChild
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=interfaceFromDerived
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=nullableAnyFromNullableNode
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=nullableBaseFromDerived
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=whenWithDifferentSubtypes
// Virtual call with a subtype result
// WASM_CHECK_INSTRUCTION_IN_FUNCTION: instruction=return_call_ref inFunction=anyFromVirtual

// Results which are not references to Kotlin class structs must stay plain calls:
// the value needs boxing or a conversion after the call.
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=anyFromInt
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=nullableIntFromInt
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=return_call inFunction=anyFromValueClass
// A JS reference is converted to `Any` by an adapter: the adapter call is the tail call, `jsAny()` stays a regular call.
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=return_call inFunction=anyFromJsAny count=1
// WASM_COUNT_INSTRUCTION_IN_FUNCTION: instruction=call inFunction=anyFromJsAny count=1

interface I {
    fun id(): Int
}

open class Base : I {
    override fun id() = 1
}

open class Derived : Base() {
    override fun id() = 2
}

class GrandChild : Derived() {
    override fun id() = 3
}

class Node(val next: Node?)

value class VC(val s: String)

abstract class Factory {
    abstract fun create(): Derived
}

class DerivedFactory : Factory() {
    override fun create(): Derived = Derived()
}

fun base(): Base = Base()
fun str(): String = "a"
fun derived(): Derived = Derived()
fun grandChild(): GrandChild = GrandChild()
fun nullableNode(): Node? = Node(null)
fun intCallee(): Int = 42
fun valueClass(): VC = VC("vc")
fun jsAny(): JsAny = "js".toJsString()

fun sameType(): Base = base()
fun anyFromString(): Any = str()
fun charSequenceFromString(): CharSequence = str()
fun baseFromDerived(): Base = derived()
fun baseFromGrandChild(): Base = grandChild()
fun interfaceFromDerived(): I = derived()
fun nullableAnyFromNullableNode(): Any? = nullableNode()
fun nullableBaseFromDerived(): Base? = derived()
fun whenWithDifferentSubtypes(x: Int): Base = when (x) {
    0 -> base()
    1 -> derived()
    else -> grandChild()
}
fun anyFromVirtual(f: Factory): Any = f.create()

fun anyFromInt(): Any = intCallee()
fun nullableIntFromInt(): Int? = intCallee()
fun anyFromValueClass(): Any = valueClass()
fun anyFromJsAny(): Any = jsAny()

fun box(): String {
    if ((sameType() as Base).id() != 1) return "FAIL sameType"
    if (anyFromString() != "a") return "FAIL anyFromString"
    if (charSequenceFromString().length != 1) return "FAIL charSequenceFromString"
    if (baseFromDerived().id() != 2) return "FAIL baseFromDerived"
    if (baseFromGrandChild().id() != 3) return "FAIL baseFromGrandChild"
    if (interfaceFromDerived().id() != 2) return "FAIL interfaceFromDerived"
    if (nullableAnyFromNullableNode() !is Node) return "FAIL nullableAnyFromNullableNode"
    if (nullableBaseFromDerived()?.id() != 2) return "FAIL nullableBaseFromDerived"
    if (whenWithDifferentSubtypes(0).id() != 1) return "FAIL when 0"
    if (whenWithDifferentSubtypes(1).id() != 2) return "FAIL when 1"
    if (whenWithDifferentSubtypes(2).id() != 3) return "FAIL when 2"
    if ((anyFromVirtual(DerivedFactory()) as Derived).id() != 2) return "FAIL anyFromVirtual"

    if (anyFromInt() != 42) return "FAIL anyFromInt"
    if (nullableIntFromInt() != 42) return "FAIL nullableIntFromInt"
    if ((anyFromValueClass() as VC).s != "vc") return "FAIL anyFromValueClass"
    if (anyFromJsAny().toString() != "js") return "FAIL anyFromJsAny: ${anyFromJsAny()}"
    return "OK"
}
