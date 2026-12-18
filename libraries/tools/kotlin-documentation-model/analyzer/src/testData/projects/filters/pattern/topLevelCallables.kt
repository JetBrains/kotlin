// MODULE: main
// INCLUDE: test.included*, test.Kept
// EXCLUDE: test.includedButExcluded
// FILE: test/TopLevel.kt
package test

fun includedFunction() {}

val includedProperty: Int = 0

fun includedButExcluded() {}

fun notIncluded() {}

val notIncludedProperty: Int = 0

fun String.includedExtension() {}

typealias includedAlias = String

class Kept
