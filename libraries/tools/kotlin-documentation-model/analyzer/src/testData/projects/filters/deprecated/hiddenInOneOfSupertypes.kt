// MODULE: main
// FILE: test/Child.kt
package test

interface HiddenFirst {
    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    fun f()
}

interface Visible {
    fun f()
}

interface AB : HiddenFirst, Visible

interface BA : Visible, HiddenFirst
