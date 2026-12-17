// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: lib
// FILE: library.kt
package library
external fun record(tag: String): Int
fun pureLeaf(n: Int): Int = n + 1
fun pureMid(n: Int): Int = pureLeaf(n) * 2
fun writeLeaf(): Int = record("L")
fun writeMid(): Int = writeLeaf()
inline fun inlineLeaf(): Int = record("I")
inline fun inlineMid(): Int = inlineLeaf()
class Target(var n: Int)
class MutateInput(target: Target) { init { target.n = 7 } }
inline fun mutateInner(target: Target): Int { target.n = 11; return 0 }
inline fun mutateOuter(target: Target): Int = mutateInner(target)

// MODULE: klib_effects(lib)
// FILE: main.kt
import library.*
// FUNCTION_HAS_EFFECTS: function=pureEntry PURE
@JsExport fun pureEntry(n: Int): Int = pureMid(n)
// FUNCTION_HAS_EFFECTS: function=writeEntry WRITE
@JsExport fun writeEntry(): Int = writeMid()
// FUNCTION_HAS_EFFECTS: function=inlineEntry WRITE
@JsExport fun inlineEntry(): Int = inlineMid()
// FUNCTION_HAS_EFFECTS: function=makeInput WRITE
@JsExport fun makeInput(target: Target): Any = MutateInput(target)
// FUNCTION_HAS_EFFECTS: function=inlineMutation WRITE
@JsExport fun inlineMutation(target: Target): Int = mutateOuter(target)
class PureHolder(n: Int) { val used = n; val unused = pureEntry(n) }
class WriteHolder { val unused = writeEntry() }
class InlineHolder { val unused = inlineEntry() }
class InputHolder(target: Target) { val unused = makeInput(target) }
class MutationHolder(target: Target) { val unused = inlineMutation(target) }
@JsExport fun createPure(n: Int): Any = PureHolder(n)
@JsExport fun readLive(value: Any): Int = (value as PureHolder).used
@JsExport fun createWrite(): Any = WriteHolder()
@JsExport fun createInline(): Any = InlineHolder()
@JsExport fun newTarget(): Target = Target(0)
@JsExport fun readTarget(target: Target): Int = target.n
@JsExport fun createInput(target: Target): Any = InputHolder(target)
@JsExport fun createMutation(target: Target): Any = MutationHolder(target)

// FILE: test.js
var trace = "";
function record(tag) { trace += tag; return 0; }
function box() {
    var api = this["klib_effects"];
    if (api.pureEntry(3) !== 8) return "Library pure value";
    var pure = api.createPure(3);
    var fields = Object.getOwnPropertyNames(pure);
    if (fields.length !== 1 || api.readLive(pure) !== 3 || pure[fields[0]] !== 3)
        return "Library pure fields: " + fields;
    if (Object.getPrototypeOf(pure).constructor.toString().includes("pureEntry(")) return "Library pure call remains";
    trace = ""; api.createWrite();
    if (trace !== "L") return "Library non-inline writer: " + trace;
    trace = ""; api.createInline();
    if (trace !== "I") return "Serialized nested inline writer: " + trace;
    var target = api.newTarget();
    if (api.readTarget(target) !== 0) return "Library input control";
    api.createInput(target);
    if (api.readTarget(target) !== 7) return "Library constructor mutation: " + api.readTarget(target);
    target = api.newTarget(); api.createMutation(target);
    if (api.readTarget(target) !== 11) return "Serialized inline mutation: " + api.readTarget(target);
    return "OK";
}
