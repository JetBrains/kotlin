// ISSUE: KT-92231
// callable: lib/Outer.inner
// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: Lib.kt
package lib

annotation class Inner(vararg val value: String)

annotation class Outer(val inner: Inner = Inner())

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}
