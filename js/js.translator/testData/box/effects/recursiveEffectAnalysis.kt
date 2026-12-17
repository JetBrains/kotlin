// TARGET_BACKEND: JS_IR
// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

object Global { var x = 10 }

// FUNCTION_HAS_EFFECTS: function=write WRITE
fun write() { Global.x = 15 }
// FUNCTION_HAS_EFFECTS: function=read READ
fun read() = Global.x
// FUNCTION_HAS_EFFECTS: function=pure PURE
fun pure() {}

// FUNCTION_HAS_EFFECTS: function=fWrite WRITE
// FUNCTION_HAS_EFFECTS: function=gWrite WRITE
// FUNCTION_HAS_EFFECTS: function=hWrite WRITE
fun fWrite(n: Int) { gWrite(n); write() }
fun gWrite(n: Int) { hWrite(n - 1); }
fun hWrite(n: Int) { if (n > 0) fWrite(n - 1) }

// FUNCTION_HAS_EFFECTS: function=fRead READ
// FUNCTION_HAS_EFFECTS: function=gRead READ
// FUNCTION_HAS_EFFECTS: function=hRead READ
fun fRead(n: Int) { gRead(n); read() }
fun gRead(n: Int) { hRead(n - 1); }
fun hRead(n: Int) { if (n > 0) fRead(n - 1) }

// FUNCTION_HAS_EFFECTS: function=fPure PURE
// FUNCTION_HAS_EFFECTS: function=gPure PURE
// FUNCTION_HAS_EFFECTS: function=hPure PURE
fun fPure(n: Int) { gPure(n); pure() }
fun gPure(n: Int) { hPure(n - 1); }
fun hPure(n: Int) { if (n > 0) fPure(n - 1) }

// FUNCTION_HAS_EFFECTS: function=outgoingA WRITE
// FUNCTION_HAS_EFFECTS: function=outgoingB WRITE
// FUNCTION_HAS_EFFECTS: function=outgoingC WRITE
// FUNCTION_HAS_EFFECTS: function=outgoingD WRITE
@JsExport fun outgoingA(n: Int): Int {
    val prefix = if (n > 0) outgoingB(n - 1) else 0
    return prefix + outgoingC(1)
}
@JsExport fun outgoingB(n: Int): Int = if (n > 0) outgoingA(n - 1) else 0
@JsExport fun outgoingC(n: Int): Int = if (n > 0) outgoingD(n - 1) else outgoingLeaf()
@JsExport fun outgoingD(n: Int): Int = outgoingC(n)
fun outgoingLeaf(): Int { OutgoingState.writes++; return 7 }
object OutgoingState { var writes = 0 }
class OutgoingAHolder { val unused = outgoingA(0) }
class OutgoingBHolder { val unused = outgoingB(1) }

fun box(): String {
    fWrite(5)
    fRead(5)
    fPure(5)
    OutgoingState.writes = 0
    OutgoingAHolder()
    if (OutgoingState.writes != 1) return "Discarded outgoing A: ${OutgoingState.writes}"
    OutgoingState.writes = 0
    OutgoingBHolder()
    if (OutgoingState.writes != 1) return "Discarded outgoing B: ${OutgoingState.writes}"
    return "OK"
}
