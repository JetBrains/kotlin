open class Base(x: Any)

interface I

fun foo(a: Any): Lazy<Int> = lazy { 1 }

fun topLevel(x: Any = fun <T : Any> a(@Suppress("a") p: T) = 0) {}

fun nested(x: Any = fun a(y: Any = fun <T : Any> b(@Suppress("b") p: T) = 0) = 0) {}

fun unnamed(x: Any = fun(y: Any) = 0) {}

class C(x: Any = fun <T : Any> a(@Suppress("a") p: T) = 0) : Base(fun <T : Any> b(@Suppress("b") p: T) = 0), I by (fun <T : Any> c(@Suppress("c") p: T) = 0) {
    constructor() : this(fun <T : Any> d(@Suppress("d") p: T) = 0)

    fun member(x: Any = fun <T : Any> e(@Suppress("e") p: T) = 0) {}

    val property by foo(fun <T : Any> f(@Suppress("f") p: T) = 0)
}

enum class E(val x: Any) {
    A(fun <T : Any> a(@Suppress("a") p: T) = 0)
}

val property by foo(fun <T : Any> a(@Suppress("a") p: T) = 0)
