// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// KJS_WITH_FULL_RUNTIME
// DISABLE_IR_VISIBILITY_CHECKS: ANY
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: marked_external_effects
// FILE: lib.kt

// FUNCTION_HAS_EFFECTS: function=markedMul PURE
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
@JsExport
fun markedMul(a: Int, b: Int): Int = imul(a, b)

// FUNCTION_HAS_EFFECTS: function=markedType PURE
@JsExport
fun markedType(value: Any?): String = jsTypeOf(value)

external fun record(): Int
class Sink(a: Int, b: Int, value: Any?) {
    val used = a
    val mul = markedMul(a, b)
    val kind = markedType(value)
    val argument = jsTypeOf(record())
}
@JsExport fun createSink(a: Int, b: Int, value: Any?): Any = Sink(a, b, value)
@JsExport fun readLive(value: Any): Int = (value as Sink).used

// FILE: test.js
var hits = 0;
function record() { hits++; return 0; }
function box() {
    var api = this["marked_external_effects"];
    if (api.markedMul(6, 7) !== 42) return "imul value";
    if (api.markedType(null) !== "object") return "typeof value";
    hits = 0;
    var sink = api.createSink(6, 7, null);
    if (hits !== 1) return "PURE callee argument: expected 1, got " + hits;
    var fields = Object.getOwnPropertyNames(sink);
    if (fields.length !== 1) return "Unused fields remain: " + fields;
    if (api.readLive(sink) !== 6 || sink[fields[0]] !== 6) return "Live field";
    var ctor = Object.getPrototypeOf(sink).constructor.toString();
    if (ctor.includes("markedMul(") || ctor.includes("markedType(")) return "PURE calls remain: " + ctor;
    return "OK";
}
