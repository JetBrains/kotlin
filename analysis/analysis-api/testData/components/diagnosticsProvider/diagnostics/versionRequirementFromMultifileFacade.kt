// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: part1.kt
@file:JvmMultifileClass
@file:JvmName("Facade")
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package lib

import kotlin.internal.RequireKotlin

@RequireKotlin("9.9", level = DeprecationLevel.WARNING)
fun functionFromPart1() {}

// FILE: part2.kt
@file:JvmMultifileClass
@file:JvmName("Facade")
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package lib

import kotlin.internal.RequireKotlin

@RequireKotlin("9.8")
fun functionFromPart2() {}

// MODULE: main(lib)
// FILE: main.kt
package main

import lib.*

fun usage() {
    functionFromPart1()
    functionFromPart2()
}
