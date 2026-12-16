// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.Hidden
// FILE: test/Color.kt
package test

annotation class Hidden

enum class Color {
    RED,
    GREEN,
    @Hidden
    BLUE,
}
