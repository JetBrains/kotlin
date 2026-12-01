// LANGUAGE: +RichErrors +FullValueClasses
// IGNORE_IR_DESERIALIZATION_TEST: ANY
//   ^^^ KT-91653 IR: add serialization support for rich errors
error class E(val x: String | RichError)
value class V(val x: String | E)
data class D(val x: String | E)

fun box(): String {
    return V("O").x as String + (D(E("K")).x as E).x as String
}
