// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

external val hostValue: Int

external class Host(tag: String) {
    var value: Int
}

// FUNCTION_HAS_EFFECTS: function=readHost WRITE
@JsExport
fun readHost(): Int = hostValue

// FUNCTION_HAS_EFFECTS: function=writeHost WRITE
@JsExport
fun writeHost(host: Host): Int {
    host.value = 7
    return 0
}

// FUNCTION_HAS_EFFECTS: function=constructHost WRITE
@JsExport
fun constructHost(): Any = Host("C")

fun box(): String = "OK"
