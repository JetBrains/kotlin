// MODULE: main
// INCLUDE: test.Outer.Inner, test.Outer.Companion
// FILE: test/Outer.kt
package test

class Outer {
    fun outerFunction() {}

    class Inner {
        fun innerFunction() {}

        class Deep {
            fun deepFunction() {}
        }
    }

    class OtherInner {
        fun otherInnerFunction() {}
    }

    companion object {
        fun companionFunction() {}
    }
}
