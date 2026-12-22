// LANGUAGE: +RichErrors

error class E1

var log = ""

open class C<T> {
    fun baz(x: T | E1) { log += "baz($x);" }
}

class D : C<E1>()

fun box(): String {
    D().baz(E1())
    if (log != "baz(E1());") return "Fail: $log"
    return "OK"
}
