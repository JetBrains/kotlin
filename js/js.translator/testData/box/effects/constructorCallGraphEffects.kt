// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: constructor_graph_effects
// FILE: lib.kt

external fun record(tag: String): Int
class Leaf { init { record("L") } }
class Root { val child = Leaf() }
open class Base { init { record("B") } }
class Derived(n: Int) : Base() { constructor() : this(0) }
class CycleNode(n: Int) { val value = cycle(n) }
// FUNCTION_HAS_EFFECTS: function=cycle WRITE
@JsExport fun cycle(n: Int): Int = if (n > 0) CycleNode(n - 1).value else { record("C"); 7 }
// FUNCTION_HAS_EFFECTS: function=makeRoot WRITE
@JsExport fun makeRoot(): Any = Root()
// FUNCTION_HAS_EFFECTS: function=makePrimary WRITE
@JsExport fun makePrimary(): Any = Derived(1)
// FUNCTION_HAS_EFFECTS: function=makeSecondary WRITE
@JsExport fun makeSecondary(): Any = Derived()
// FUNCTION_HAS_EFFECTS: function=makeCycle WRITE
@JsExport fun makeCycle(n: Int): Any = CycleNode(n)
class RootHolder { val unused = makeRoot() }
class PrimaryHolder { val unused = makePrimary() }
class SecondaryHolder { val unused = makeSecondary() }
class CycleHolder { val unused = makeCycle(2) }
@JsExport fun createRoot(): Any = RootHolder()
@JsExport fun createPrimary(): Any = PrimaryHolder()
@JsExport fun createSecondary(): Any = SecondaryHolder()
@JsExport fun createCycle(): Any = CycleHolder()
@JsExport fun readCycle(value: Any): Int = (value as CycleNode).value

// FILE: test.js
var trace = "";
function record(tag) { trace += tag; return 0; }
function box() {
    var api = this["constructor_graph_effects"];
    var cases = ["createRoot", "createPrimary", "createSecondary", "createCycle"];
    var expected = ["L", "B", "B", "C"];
    for (var i = 0; i < cases.length; i++) {
        trace = ""; api[cases[i]]();
        if (trace !== expected[i]) return cases[i] + ": expected " + expected[i] + ", got " + trace;
    }
    trace = "";
    if (api.readCycle(api.makeCycle(2)) !== 7 || trace !== "C") return "Retained cycle value/trace: " + trace;
    return "OK";
}
