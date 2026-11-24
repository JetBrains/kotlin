// TARGET_BACKEND: WASM
// ISSUE: KT-91749
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=viaInterface
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=struct.new inFunction=viaInterface
// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=getOrBoxInt inFunction=viaParent
// WASM_CHECK_INSTRUCTION_NOT_IN_FUNCTION: instruction=struct.new inFunction=viaParent
// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=getOrBoxInt inFunction=nullablePrimitive$default

interface Defaults {
    fun compute(x: Int = 41, y: Int = 1): Int
}
abstract class Parent : Defaults
class Named : Parent() {
    override fun compute(x: Int, y: Int): Int = x + y
}
open class SuperParent : Parent() {
    override fun compute(x: Int, y: Int): Int = x + y
}
class Overriding : SuperParent() {
    override fun compute(x: Int, y: Int): Int = 1000 + super.compute(x, y)
    fun explicitSuper(x: Int, y: Int): Int = super.compute(x, y)
}

fun viaInterface(target: Defaults, x: Int): Int = target.compute(x)
fun viaParent(target: Parent, x: Int): Int = target.compute(x)

fun nullablePrimitive(x: Int? = 5): Int? = x

fun box(): String {
    if (nullablePrimitive() != 5 || nullablePrimitive(null) != null || nullablePrimitive(0) != 0) return "FAIL nullable control"
    val named = Named()
    val namedParent: Parent = named
    val anonymous = object : Parent() {
        override fun compute(x: Int, y: Int): Int = 100 + x + y
    }
    val anonymousParent: Parent = anonymous
    if (viaInterface(named, 0) != 1 || named.compute() != 42) return "FAIL named"
    if (viaInterface(anonymous, 0) != 101 || anonymous.compute() != 142) return "FAIL anonymous"
    if (viaInterface(named, 0) != named.compute(0, 1)) return "FAIL explicit named"
    if (viaInterface(anonymous, 0) != anonymous.compute(0, 1)) return "FAIL explicit anonymous"
    if (viaParent(namedParent, 0) != 1 || namedParent.compute() != 42 || namedParent.compute(0, 0) != 0)
        return "FAIL named parent"
    if (viaParent(anonymousParent, 0) != 101 || anonymousParent.compute() != 142 || anonymousParent.compute(0, 0) != 100)
        return "FAIL anonymous parent"

    val overriding = Overriding()
    val overridingParent: Parent = overriding
    if (overriding.compute() != 1042 || overriding.compute(0) != 1001 || overriding.compute(y = 0) != 1041)
        return "FAIL overriding defaults"
    if (overriding.compute(0, 0) != 1000 || viaParent(overridingParent, 0) != 1001 || overridingParent.compute() != 1042)
        return "FAIL overriding dispatch"
    if (overriding.explicitSuper(0, 0) != 0 || overriding.explicitSuper(41, 1) != 42)
        return "FAIL explicit super"
    return "OK"
}
