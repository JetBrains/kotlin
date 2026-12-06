// LANGUAGE: -ResolveEqualsRhsInDependentContextWithCompletion

class Callbacks

inline fun of(callback: () -> Unit): Callbacks = Callbacks()

fun takeB(b: Boolean, a: Any) = Unit

fun test(c: Callbacks) {
    var a: Any?
    a = 42
    // With the feature disabled, the right side of `==` completes `of(...)` before `takeB(...)`
    takeB(c == of({ a = null }), <expr>a</expr>)
}
