// ISSUE: KT-93101
// IGNORE_FIR
// The search finds the `expect` declaration in a file which is not part of the library module's content scope, and fails with an exception:
// "Expected KaLibraryModule or KaLibrarySourceModule, but KaNotUnderContentRootModuleImpl found" for a library use-site module, and
// "Cannot provide a resolution strategy for `KaNotUnderContentRootModuleImpl`" for a source use-site module.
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
