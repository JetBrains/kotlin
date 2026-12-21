// WITH_STDLIB

// MODULE: lib
// MODULE_KIND: LibraryBinary
// FILE: lib.kt
package lib

import kotlin.reflect.KSuspendFunction0

suspend fun target(): String = "OK"

// JVM return type descriptor: Lkotlin/reflect/KFunction;
fun reference(): KSuspendFunction0<String> = ::target

// MODULE: main(lib)
// FILE: main.kt
import lib.reference

fun test() {
    ref<caret>erence()
}
