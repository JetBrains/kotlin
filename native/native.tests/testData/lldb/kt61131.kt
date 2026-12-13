// KIND: STANDALONE_LLDB
// FREE_COMPILER_ARGS: -Xbinary=enableDebugTransparentStepping=false
// INPUT_DATA_FILE: kt61131.in
// OUTPUT_DATA_FILE: kt61131.out

// Ignored due to KT-91198
// IGNORE_NATIVE: cacheMode=INCREMENTAL_PER_FILE
// FILE: kt61131-1.kt



class FooImpl : Foo {
    override fun bar() = "zzz"
}

fun call_bar(foo: Foo) {
    val s1 = foo.bar()
    val s2 = foo.bar()
    println(s1 + s2)
}

fun main() {
    call_bar(FooImpl())
}

// FILE: kt61131-2.kt



interface Foo {
    fun bar(): String
}
