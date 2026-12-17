// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// RUN_PLAIN_BOX_FUNCTION
// INFER_MAIN_MODULE

// MODULE: external_declaration_effects
// FILE: lib.kt

external val hostValue: Int
external class Host(tag: String) { var value: Int }
// FUNCTION_HAS_EFFECTS: function=readHost WRITE
@JsExport fun readHost(): Int = hostValue
// FUNCTION_HAS_EFFECTS: function=writeHost WRITE
@JsExport fun writeHost(host: Host): Int { host.value = 7; return 0 }
// FUNCTION_HAS_EFFECTS: function=constructHost WRITE
@JsExport fun constructHost(): Any = Host("C")
class ReadSink { val unused = readHost() }
class WriteSink(host: Host) { val unused = writeHost(host) }
class ConstructSink { val unused = constructHost() }
@JsExport fun createReadSink(): Any = ReadSink()
@JsExport fun createWriteSink(host: Host): Any = WriteSink(host)
@JsExport fun createConstructSink(): Any = ConstructSink()

// FILE: test.js
var reads = 0, writes = 0, constructed = 0;
Object.defineProperty(this, "hostValue", {get: function () { reads++; return 3; }, configurable: true});
function Host(tag) { constructed++; this.stored = 0; }
Object.defineProperty(Host.prototype, "value", {
    get: function () { return this.stored; },
    set: function (value) { writes++; this.stored = value; }
});
function box() {
    var api = this["external_declaration_effects"];
    reads = 0; api.createReadSink();
    if (reads !== 1) return "External getter: expected 1, got " + reads;
    var host = new Host("S");
    writes = 0; api.createWriteSink(host);
    if (writes !== 1) return "External setter: expected 1, got " + writes;
    if (host.stored !== 7) return "External setter value: " + host.stored;
    constructed = 0; api.createConstructSink();
    if (constructed !== 1) return "External constructor: expected 1, got " + constructed;
    return "OK";
}
