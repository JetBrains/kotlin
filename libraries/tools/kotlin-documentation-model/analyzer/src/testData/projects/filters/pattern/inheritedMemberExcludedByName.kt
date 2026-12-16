// MODULE: main
// EXCLUDE: test.HiddenBase
// FILE: test/Child.kt
package test

open class HiddenBase {
    fun hiddenBaseMember() {}
}

class VisibleChild : HiddenBase() {
    fun own() {}
}
