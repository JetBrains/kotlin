// MODULE: main
// INCLUDE: test.Outer.Inner.Included
// FILE: test/Outer.kt
package test

class Outer {
    fun outerFunction() {}

    class Inner {
        fun notIncluded() {}

        class Included
    }

    class OtherInner {
        fun notIncluded() {}
    }
}
