// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +MultiPlatformProjects +FullValueClasses
// MODULE: commonjs
// FILE: commonjs.kt

import kotlin.jvm.JvmInline

@JvmInline
expect value class Val(val x: Int)

expect value class ForRef(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!>s: String<!>)

// MODULE: js()()(commonjs)
// FILE: js.kt

actual inline value class Val(val x: Int)

actual inline value class <!EXPECT_ACTUAL_INCOMPATIBLE_CLASS_MODIFIERS!>ForRef<!>(val s: String)
