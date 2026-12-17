// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: shared_graph_effects
// FILE: lib.kt

// FUNCTION_HAS_EFFECTS: function=rootA WRITE
@JsExport fun rootA(n: Int): Int = writeLeaf(n) + pureSibling(n)
// FUNCTION_HAS_EFFECTS: function=rootB WRITE
@JsExport fun rootB(n: Int): Int = pureSibling(n) + writeLeaf(n)
class SinkA { val unused = rootA(3) }
class SinkB { val unused = rootB(4) }
@JsExport fun createA(): Any = SinkA()
@JsExport fun createB(): Any = SinkB()

// FILE: helpers.kt
external fun record(): Int
fun writeLeaf(n: Int): Int { record(); return n * 2 }
// FUNCTION_HAS_EFFECTS: function=pureSibling PURE
@JsExport fun pureSibling(n: Int): Int = n

// FILE: test.js
var writes = 0;
function record() { writes++; return 0; }
function box() {
    var api = this["shared_graph_effects"];
    writes = 0; api.createA();
    if (writes !== 1) return "Discarded root A: " + writes;
    writes = 0; api.createB();
    if (writes !== 1) return "Discarded root B: " + writes;
    return "OK";
}
