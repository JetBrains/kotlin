// MODULE: main
// FILE: test/Child.kt
package test

interface Root {
    fun foo()

    fun bar()
}

@Deprecated("hidden", level = DeprecationLevel.HIDDEN)
open class HiddenMiddle : Root {
    override fun foo() {}

    override fun bar() {}
}

class ChildOfHiddenMiddle : HiddenMiddle() {
    override fun foo() {}
}

class ChildOfHiddenMiddleAndRoot : HiddenMiddle(), Root {
    override fun foo() {}
}

open class VisibleMiddle : Root {
    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    override fun foo() {}

    override fun bar() {}
}

class ChildOfVisibleMiddle : VisibleMiddle() {
    override fun foo() {}
}
