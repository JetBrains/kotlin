// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: interface_default_effects
// FILE: lib.kt

external fun record(tag: String): Int
interface Default { fun touch(): Int = record("I") }
class Leaf : Default
open class Parent { fun touch(): Int = record("F") }
class Child : Parent()
object Singleton : Default
// FUNCTION_HAS_EFFECTS: function=interfaceCall WRITE
@JsExport fun interfaceCall(value: Leaf): Int = value.touch()
// FUNCTION_HAS_EFFECTS: function=finalCall WRITE
@JsExport fun finalCall(value: Child): Int = value.touch()
// FUNCTION_HAS_EFFECTS: function=singletonCall WRITE
@JsExport fun singletonCall(): Int = Singleton.touch()
class InterfaceSink(value: Leaf) { val unused = interfaceCall(value) }
class FinalSink(value: Child) { val unused = finalCall(value) }
class SingletonSink { val unused = singletonCall() }
@JsExport fun createInterface(): Any = InterfaceSink(Leaf())
@JsExport fun createFinal(): Any = FinalSink(Child())
@JsExport fun createSingleton(): Any = SingletonSink()

// FILE: test.js
var trace = "";
function record(tag) { trace += tag; return 0; }
function box() {
    var api = this["interface_default_effects"];
    trace = ""; api.createInterface();
    if (trace !== "I") return "Interface default: expected I, got " + trace;
    trace = ""; api.createFinal();
    if (trace !== "F") return "Inherited final member: expected F, got " + trace;
    trace = ""; api.createSingleton();
    if (trace !== "I") return "Singleton default: expected I, got " + trace;
    return "OK";
}
