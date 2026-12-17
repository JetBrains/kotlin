// TARGET_BACKEND: JS_IR
// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: probe_dynamic_write
// FILE: lib.kt

// FUNCTION_HAS_EFFECTS: function=operate WRITE
fun operate(value: dynamic): Int {
    value.field = 7
    return 0
}

class Sink(value: dynamic) {
    val unused = operate(value)
}

@JsExport
fun createSink(value: dynamic): Any = Sink(value)

// FUNCTION_HAS_EFFECTS: function=invokeMethod WRITE
@JsExport
fun invokeMethod(value: dynamic): Int { value.touch(); return 0 }
class InvokeSink(value: dynamic) { val unused = invokeMethod(value) }
@JsExport fun createInvokeSink(value: dynamic): Any = InvokeSink(value)

// FILE: test.js

var input = {field: 0};

function box() {
    const sink = this["probe_dynamic_write"].createSink(input);
    if (input.field !== 7) return "Dynamic write was lost: " + input.field;
    var calls = 0;
    var receiver = {touch: function () {
        if (this !== receiver) throw "Dynamic INVOKE receiver changed";
        calls++;
    }};
    this["probe_dynamic_write"].createInvokeSink(receiver);
    if (calls !== 1) return "Dynamic INVOKE: expected 1, got " + calls;
    return "OK";
}
