// MODULE: main
// INCLUDE: test.Hidden.Nested
// EXCLUDE_ANNOTATED_WITH: test.SuppressMe
// FILE: test/Hidden.kt
package test

annotation class SuppressMe

@SuppressMe
class Hidden {
    fun member() {}

    class Nested {
        fun nestedMember() {}
    }
}

class Visible {
    fun member() {}
}
