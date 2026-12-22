// callable: lib/Subject.myLazy
// MODULE: lib
// TARGET_PLATFORM: JS
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

class Subject {
    val myLazy by lazy { "wow" }
}

// MODULE: main(lib)
// FILE: main.kt
fun main() {
}
