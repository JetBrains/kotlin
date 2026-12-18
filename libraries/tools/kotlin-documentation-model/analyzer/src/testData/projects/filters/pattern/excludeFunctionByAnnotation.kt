// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.SuppressMe
// FILE: test/Functions.kt

package test
annotation class SuppressMe

class Container {
    @SuppressMe
    fun annotated() {}

    fun notAnnotated() {}
}
