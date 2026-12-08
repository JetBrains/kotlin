// LANGUAGE: +LateinitVals
class Counter {
    operator fun plus(other: Int): Counter = this
    operator fun plusAssign(other: Int) {}
}

class Foo {
    lateinit val counter: Counter
}

fun usage(foo: Foo) {
    foo.counter +<caret>= 1
}
