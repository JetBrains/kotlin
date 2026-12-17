// ONLY_IR_DCE
// ENABLE_UNUSED_PROPERTY_DCE

// FILE: main.kt
external var hits: Int

external fun record(): Int

class Sink {
    val unused = jsTypeOf(record())
}

fun box(): String {
    hits = 0
    Sink()
    if (hits != 1) return "PURE callee argument: expected 1, got $hits"
    return "OK"
}

// FILE: host.js
var hits = 0;

function record() {
    hits++;
    return 0;
}
