// MODULE: main
// FILE: test/Child.kt
package test

@Deprecated("hidden", level = DeprecationLevel.HIDDEN)
open class HiddenGeneric<T> {
    fun leaked(t: T) {}

    val leakedProp: T? = null

    fun notGeneric() {}
}

class Child : HiddenGeneric<String>() {
    fun own() {}
}
