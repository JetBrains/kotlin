// WITH_STDLIB
// DUMP_IR_AFTER_INLINE
// FILE: 1.kt
class Outer<O>(val x: O) {
    inner class Inner<I>(val y: I) {
        inline fun <R> test(r: R) = object {
            fun run(): R {
                class LocalClass<A, B>() {
                    fun foo(): R = r
                    fun bar(): I = y
                    fun baz(): O = x
                }

                val list: List<LocalClass<O, String>> = listOf()

                return LocalClass<O, String>().foo()
            }
        }

        fun testInner() {
            test("K")
        }
    }

    fun testOuter() {
        Inner("I").test("K")
    }
}

// FILE: 2.kt

fun box(): String {
    Outer("O").Inner("I").test("K")
    return "OK"
}
