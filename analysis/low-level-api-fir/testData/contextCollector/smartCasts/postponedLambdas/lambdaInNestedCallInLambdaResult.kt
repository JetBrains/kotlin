class Callbacks

fun of(callback: () -> Unit): Callbacks = Callbacks()

fun two(first: () -> Callbacks, second: () -> Unit) = Unit

fun takeAny(a: Any) = Unit

fun test() {
    var a: Any?
    a = 42
    // Unlike with a generic return type of the first lambda, the compiler completes `of` on its own
    two({ of({ a = 1 }) }, { takeAny(<expr>a</expr>) })
}
