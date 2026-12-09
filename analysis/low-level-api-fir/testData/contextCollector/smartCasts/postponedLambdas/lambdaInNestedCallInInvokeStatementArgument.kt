class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

inline fun block(body: () -> Unit) = body()

fun takeInt(i: Int) = Unit

fun test(take: (Callbacks) -> Unit) {
    var a: Any?
    block {
        a = 42
        // The statement `take(...)` completes `of(...)` before `takeInt(...)`
        take(of({ a = 1 }))
        takeInt(<expr>a</expr>)
    }
}
