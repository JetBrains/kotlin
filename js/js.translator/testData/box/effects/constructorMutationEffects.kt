// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: constructor_mutation_effects
// FILE: lib.kt

class Target(var n: Int)
class PureCell(val n: Int)
class MutateInput(target: Target) { init { target.n = 7 } }
class Snapshot(target: Target) { val value = target.n }
fun writeInput(target: Target): Int { target.n = 7; return 3 }
// Keep this field unread to exercise removal of the store, preserving its RHS.
class FromWrite(target: Target) { val unused = writeInput(target) }
var escaped: Escape? = null
class Escape(val tag: Int) { init { escaped = this } }
// FUNCTION_HAS_EFFECTS: function=makePure PURE
@JsExport fun makePure(n: Int): Any = PureCell(n)
// FUNCTION_HAS_EFFECTS: function=makeInput WRITE
@JsExport fun makeInput(target: Target): Any = MutateInput(target)
// FUNCTION_HAS_EFFECTS: function=keepSnapshot READ
@JsExport fun keepSnapshot(target: Target): Any = Snapshot(target)
// FUNCTION_HAS_EFFECTS: function=makeFromWrite WRITE
@JsExport fun makeFromWrite(target: Target): Any = FromWrite(target)
// FUNCTION_HAS_EFFECTS: function=makeEscape WRITE
@JsExport fun makeEscape(): Any = Escape(7)
// FUNCTION_HAS_EFFECTS: function=localRhs WRITE
@JsExport fun localRhs(target: Target): Int {
    // Exercise IrSetValue with an effectful RHS, rather than only an initializer.
    var x = 0
    x = writeInput(target)
    return x
}
class PureHolder(n: Int) { val used = n; val unused = makePure(n) }
class InputHolder(target: Target) { val unused = makeInput(target) }
class WriteHolder(target: Target) { val unused = makeFromWrite(target) }
class LocalHolder(target: Target) { val unused = localRhs(target) }
class EscapeHolder { val unused = makeEscape() }
@JsExport fun createPureHolder(n: Int): Any = PureHolder(n)
@JsExport fun readLive(value: Any): Int = (value as PureHolder).used
@JsExport fun readPure(value: Any): Int = (value as PureCell).n
@JsExport fun newTarget(n: Int): Target = Target(n)
@JsExport fun readTarget(target: Target): Int = target.n
@JsExport fun createInputHolder(target: Target): Any = InputHolder(target)
@JsExport fun createWriteHolder(target: Target): Any = WriteHolder(target)
@JsExport fun createLocalHolder(target: Target): Any = LocalHolder(target)
@JsExport fun readSnapshot(value: Any): Int = (value as Snapshot).value
@JsExport fun createEscapeHolder(): Any = EscapeHolder()
@JsExport fun escapedValue(): Any? = escaped
@JsExport fun escapedTag(): Int = escaped?.tag ?: -1
@JsExport fun resetEscape() { escaped = null }

// FILE: test.js
function box() {
    var api = this["constructor_mutation_effects"];
    if (api.readPure(api.makePure(7)) !== 7) return "Pure own-field value";
    var pure = api.createPureHolder(7);
    var fields = Object.getOwnPropertyNames(pure);
    if (fields.length !== 1 || api.readLive(pure) !== 7 || pure[fields[0]] !== 7)
        return "Pure holder fields: " + fields;
    if (Object.getPrototypeOf(pure).constructor.toString().includes("makePure(")) return "Pure constructor call remains";
    var input = api.newTarget(0);
    if (api.readTarget(input) !== 0) return "Input control";
    api.createInputHolder(input);
    if (api.readTarget(input) !== 7) return "Constructor input mutation: " + api.readTarget(input);
    var snapshot = api.keepSnapshot(input);
    if (api.readSnapshot(snapshot) !== 7) return "Constructor RHS read";
    input = api.newTarget(0); api.createWriteHolder(input);
    if (api.readTarget(input) !== 7) return "Constructor RHS write: " + api.readTarget(input);
    input = api.newTarget(0); api.createLocalHolder(input);
    if (api.readTarget(input) !== 7) return "Local assignment RHS write: " + api.readTarget(input);
    api.resetEscape();
    if (api.escapedValue() !== null) return "Escape control";
    api.createEscapeHolder();
    if (api.escapedValue() === null || api.escapedTag() !== 7) return "Constructor this escape";
    return "OK";
}
