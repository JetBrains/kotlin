// DUMP_IR

// MODULE: common
// MODULE_KIND: Source
// FILE: source.kt
package test

import org.jetbrains.kotlinx.dataframe.*
import org.jetbrains.kotlinx.dataframe.api.*

class A {
    fun hi() = "hi"

    fun execute() {
        val df = dataFrameOf("name" to listOf("Alice", "Bob"), "age" to listOf(25, 30))
        df.add("test") { 42 }
        <caret_context>
    }
}


// MODULE: main
// MODULE_KIND: CodeFragment
// CONTEXT_MODULE: common

// FILE: fragment.kt
// CODE_FRAGMENT_KIND: EXPRESSION
this.hi()
