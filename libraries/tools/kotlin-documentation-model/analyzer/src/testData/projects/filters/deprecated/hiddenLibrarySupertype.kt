// MODULE: lib
// FILE: lib/HiddenLib.kt
package lib

@Deprecated("hidden", level = DeprecationLevel.HIDDEN)
open class HiddenLib {
    fun inheritedFromHidden() {}
}

// MODULE: main(lib)
// FILE: test/Child.kt
package test

class Child : lib.HiddenLib() {
    fun own() {}
}
