// ISSUE: KT-93101
// callable: sample/foo

// MODULE: library
// MODULE_KIND: LibraryBinary
// TARGET_PLATFORM: JVM
// FILE: foo.kt

package sample

fun foo() {}

// FILE: fooCommon.kt
// LIBRARY_LEGACY_COMMON_METADATA

package sample

expect fun foo()

// MODULE: main(library)
// TARGET_PLATFORM: JVM
// FILE: main.kt

package test

fun test() {
    sample.f<caret>oo()
}
