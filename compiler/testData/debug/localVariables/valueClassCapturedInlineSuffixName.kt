// TARGET_BACKEND: JVM
// WITH_STDLIB
// FILE: test.kt

// A lambda captures a parameter `iv`. The encoded field name `$$v$c$kotlin$_UInt$$iv` ends with `$iv`, like the suffix of an inlined variable.
inline fun run2(block: () -> Int): Int = block()

fun caller(iv: UInt): Int {
    val f = { run2 { iv.toInt() } }
    return f()
}

fun box() {
    caller(42u)
}

// EXPECTATIONS JVM +USE_INLINE_SCOPES_NUMBERS
// test.kt:14 box:
// test.kt:9 caller-WZ4Q5Ns: $v$c$kotlin$_UInt$$iv:int=42:int
// test.kt:10 caller-WZ4Q5Ns: $v$c$kotlin$_UInt$$iv:int=42:int, f:kotlin.jvm.functions.Function0=TestKt$<lambda>
// test.kt:9 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int
// test.kt:6 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int, $i$f$run2\1\9:int=0:int
// test.kt:9 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int, $i$f$run2\1\9:int=0:int, $i$a$-run2-TestKt$caller$f$1$1\2\43\0:int=0:int
// test.kt:6 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int, $i$f$run2\1\9:int=0:int
// test.kt:9 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int
// test.kt:10 caller-WZ4Q5Ns: $v$c$kotlin$_UInt$$iv:int=42:int, f:kotlin.jvm.functions.Function0=TestKt$<lambda>
// test.kt:14 box:
// test.kt:15 box:

// EXPECTATIONS JVM
// test.kt:14 box:
// test.kt:9 caller-WZ4Q5Ns: $v$c$kotlin$_UInt$$iv:int=42:int
// test.kt:10 caller-WZ4Q5Ns: $v$c$kotlin$_UInt$$iv:int=42:int, f:kotlin.jvm.functions.Function0=TestKt$<lambda>
// test.kt:9 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int
// test.kt:6 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int, $i$f$run2:int=0:int
// test.kt:9 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int, $i$f$run2:int=0:int, $i$a$-run2-TestKt$caller$f$1$1:int=0:int
// test.kt:6 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int, $i$f$run2:int=0:int
// test.kt:9 caller_WZ4Q5Ns$lambda$0: $$v$c$kotlin$_UInt$$iv:int=42:int
// test.kt:10 caller-WZ4Q5Ns: $v$c$kotlin$_UInt$$iv:int=42:int, f:kotlin.jvm.functions.Function0=TestKt$<lambda>
// test.kt:14 box:
// test.kt:15 box:
