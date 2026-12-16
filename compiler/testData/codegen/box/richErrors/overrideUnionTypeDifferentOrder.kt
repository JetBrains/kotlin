// ISSUE: KT-92211
// LANGUAGE: +RichErrors
// IGNORE_BACKEND_K2: ANY
// IGNORE_IR_DESERIALIZATION_TEST: ANY
//   ^^^ KT-91653 IR: add serialization support for rich errors
error class Err
error class Err2

interface I {
    fun foo(x: String | Err | Err2): String
}

class C : I {
    override fun foo(x: String | Err2 | Err): String = if (x is String) x else "FAIL"
}

fun box() = C().foo("O") + (C() as I).foo("K")
