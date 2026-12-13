// DUMP_IR_OF_PREPROCESSED_INLINE_FUNCTIONS
// WITH_STDLIB
class Outer<O>(val x: O) {
    inline fun <R> test(r: R) = object {
        fun run(): R {
            class LocalClass<A, B>() {
                fun foo(): R = r
                fun baz(): O = x
            }
            return LocalClass<O, R>().foo()
        }
    }
}

fun box(): String {
    return "OK"
}
