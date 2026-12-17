// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: inner_outer_effects
// FILE: lib.kt

class Outer {
    var n = 0
    inner class Inner { init { this@Outer.n = 7 } }
    fun spawn(): Any = Inner()
}
// FUNCTION_HAS_EFFECTS: function=makeInner WRITE
@JsExport fun makeInner(outer: Outer): Any = outer.spawn()
class Holder(outer: Outer) { val unused = makeInner(outer) }
@JsExport fun newOuter(): Outer = Outer()
@JsExport fun readOuter(outer: Outer): Int = outer.n
@JsExport fun createHolder(outer: Outer): Any = Holder(outer)

// FILE: test.js
function box() {
    var api = this["inner_outer_effects"];
    var outer = api.newOuter();
    if (api.readOuter(outer) !== 0) return "Fresh outer control";
    api.createHolder(outer);
    if (api.readOuter(outer) !== 7) return "Inner constructor outer mutation: " + api.readOuter(outer);
    return "OK";
}
