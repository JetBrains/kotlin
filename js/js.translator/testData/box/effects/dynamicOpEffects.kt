// TARGET_BACKEND: JS_IR
// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION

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
fun invokeMethod(value: dynamic): Int {
    value.touch()
    return 0
}

// FILE: test.js

var input = {field: 0};

function box() {
    const sink = this["probe_dynamic_write"].createSink(input);
    if (input.field !== 7) return "Dynamic write was lost: " + input.field;
    return "OK";
}
