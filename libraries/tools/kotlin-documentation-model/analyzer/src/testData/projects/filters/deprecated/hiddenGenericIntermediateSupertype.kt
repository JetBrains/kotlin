// MODULE: main
// FILE: test/Child.kt
package test

interface Root<T> {
    fun foo(t: T)
}

@Deprecated("hidden", level = DeprecationLevel.HIDDEN)
open class HiddenMiddle<T> : Root<T> {
    override fun foo(t: T) {}

    fun leaked(t: T) {}
}

class ChildOfHiddenMiddle : HiddenMiddle<String>() {
    fun own() {}
}
