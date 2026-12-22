// ISSUE: KT-93101
// class: sample/Foo

// MODULE: library
// MODULE_KIND: LibraryBinary
// TARGET_PLATFORM: JVM
// FILE: Foo.kt

package sample

class Foo

// FILE: FooCommon.kt
// LIBRARY_LEGACY_COMMON_METADATA

package sample

expect class Foo

// MODULE: main(library)
// TARGET_PLATFORM: JVM
// FILE: main.kt

package test

fun test(foo: sample.F<caret>oo) {}
