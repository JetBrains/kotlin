// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.Annotation
// FILE: test/Child.kt
package test

annotation class Annotation
open class Base {

    @Annotation
    fun inherited() {}

    @Annotation
    open fun inheritedAndOverriden() {}
}

class Child : Base() {
    fun own() {}

    override fun inheritedAndOverriden() {}
}
