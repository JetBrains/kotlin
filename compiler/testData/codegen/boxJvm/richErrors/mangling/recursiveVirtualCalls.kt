// LANGUAGE: +RichErrors

error class Err

open class A {
    open fun f(xs: List<Int | Err>, n: Int): Int = if (n == 0) 0 else f(xs, n - 1)
}

class B : A() {
    override fun f(xs: List<Int | Err>, n: Int): Int = 1 + super.f(xs, n)
}

fun box(): String {
    val result = B().f(emptyList<Int | Err>(), 2)
    return if (result == 3) "OK" else "Fail: $result"
}
