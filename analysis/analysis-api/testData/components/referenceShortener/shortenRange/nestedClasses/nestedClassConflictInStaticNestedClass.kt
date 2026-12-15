// LANGUAGE: +ImprovedTypeParameterCapturing
// FILE: main.kt
package a.b.c

open class Base<T> {
    class Conflict
    inner class BaseInner
}

class Outer<T> : Base<T>() {
    class Conflict

    class Nested {
        fun f() {
            <expr>val x: a.b.c.Outer.Conflict? = null</expr>
        }
    }
}
