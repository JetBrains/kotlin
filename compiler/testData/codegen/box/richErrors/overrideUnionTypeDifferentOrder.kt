// ISSUE: KT-92211
// LANGUAGE: +RichErrors
error class Err
error class Err2

interface I {
    fun foo(x: String | Err | Err2): String
}

class C : I {
    override fun foo(x: String | Err2 | Err): String = if (x is String) x else "FAIL"
}

fun box() = C().foo("O") + (C() as I).foo("K")
