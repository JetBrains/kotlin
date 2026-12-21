// MODULE: main
// FILE: sample/Test.kt
package sample

class Outer<OUTER> {
    inner class Inner<INNER> {
        // the return type refers to the type parameter of the outer class
        fun foo(): OUTER = TODO()
    }
}

// the bounds of T, S and R refer to each other
fun <T, S, R> recursiveBound(t: T, s: S, r: R) where T : List<S>, S : List<R>, R : List<S> = Unit
