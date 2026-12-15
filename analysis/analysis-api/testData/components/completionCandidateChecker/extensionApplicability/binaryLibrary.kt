// MODULE: lib
// MODULE_KIND: LibraryBinaryDecompiled
// FILE: lib.kt
class A
class B

fun A.onAFromLib() {}
fun B.onBFromLib() {}

// MODULE: main(lib)
// FILE: main.kt
fun A.onA() {}

fun test(a: A) {
    a.<caret>
}
