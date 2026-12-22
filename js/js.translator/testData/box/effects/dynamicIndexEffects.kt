// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

var hits = 0
fun mark(): Int { hits++; return 0 }
fun receiver(): dynamic { mark(); return js("[7]") }
class IndexSink(a: dynamic) { val unused = a[mark()] }
class ReceiverSink { val unused = receiver()[0] }

fun box(): String {
    hits = 0
    IndexSink(js("[7]"))
    val index = hits
    hits = 0
    ReceiverSink()
    val receiver = hits
    return if (index == 1 && receiver == 1) "OK" else "index=$index, receiver=$receiver"
}
