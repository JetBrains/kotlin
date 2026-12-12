// LANGUAGE: +MultiPlatformProjects

// MODULE: common
// TARGET_PLATFORM: Common
// FILE: common.kt
package test

expect class Foo<T>

// MODULE: main()()(common)
// TARGET_PLATFORM: JVM
// FILE: main.kt
package test

actual class Foo<T>

fun test(foo: Foo<Int>) {
    f<caret_type>oo
}
