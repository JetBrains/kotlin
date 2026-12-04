// LANGUAGE: +LateinitVals
// TARGET_BACKEND: JVM
// WITH_STDLIB
// MODULE: lib
// FILE: lib.kt

class Holder {
    @set:JvmName("assign")
    lateinit val value: String

    companion object {
        @JvmStatic
        @set:JvmName("assignStatic")
        lateinit val static: String
    }
}

// FILE: facade.kt

@file:JvmName("Facade")
@file:JvmMultifileClass

@set:JvmName("assignTopLevel")
lateinit val topLevel: String

// MODULE: main(lib)
// FILE: main.kt

fun box(): String {
    val holder = Holder()
    holder.value = "O"
    Holder.static = "K"
    topLevel = "!"

    val result = holder.value + Holder.static + topLevel
    return if (result == "OK!") "OK" else "FAIL: $result"
}
