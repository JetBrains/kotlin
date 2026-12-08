// LANGUAGE: +LateinitVals
// KEEP-0455 excludes `counter = counter.plus(1)` for a `lateinit val`, but the compiler still resolves `+=` to `plus`
class Counter {
    operator fun plus(other: Int): Counter = this
}

class Foo {
    lateinit val counter: Counter
}

fun usage(foo: Foo) {
    foo.counter +<caret>= 1
}
