// DUMP_IR

// MODULE: common
// MODULE_KIND: Source
// FILE: source.kt
package test

import org.jetbrains.kotlinx.dataframe.*
import org.jetbrains.kotlinx.dataframe.api.*

class A {
    fun hi() = "hi"
    fun execute(): String {
        val df = dataFrameOf("a" to listOf(1))
        df.add("test") { 42 }
        return <caret_stack_0>runBlock { this.hi() }   // `this` = body-resolve receiver
    }
}
inline fun runBlock(block: () -> String): String {
    <caret_context>val x = 1
    return block()
}

// MODULE: main
// MODULE_KIND: CodeFragment
// CONTEXT_MODULE: common

// FILE: fragment.kt
// CODE_FRAGMENT_KIND: EXPRESSION
block()
