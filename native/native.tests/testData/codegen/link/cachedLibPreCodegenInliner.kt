// NATIVE_STANDALONE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_PER_FILE_EVERYWHERE
// DISABLE_NATIVE: optimizationMode=OPT && cacheMode=STATIC_USE_HEADERS_EVERYWHERE
// FREE_COMPILER_ARGS: -Xbinary=preCodegenInlineThreshold=40

// MODULE: lib
// FILE: lib.kt

interface Callback {
    fun call(x: Int): Int
}

// With a cached library, this call site is only known by its DFG: there is no IR to analyze.
fun runCallback(callback: Callback, x: Int): Int = callback.call(x)

open class Base {
    open fun foo(): Int = 1
}

class LibDerived : Base() {
    override fun foo(): Int = 2
}

private val libList = listOf(10, 20)

private fun libSmall(x: Int) = x + libList[0]

fun libUsesSmall(x: Int) = libSmall(x) * 2

// MODULE: main(lib)
// FILE: a.kt

val list = mutableListOf("x")

fun touch() = list.size

fun use() = list.size + 1

// FILE: main.kt

class MyCallback : Callback {
    override fun call(x: Int) = use() + x
}

class MainDerived : Base() {
    override fun foo(): Int = 3
}

// A virtual call with some of the possible callees residing in the cached library.
fun callFoo(base: Base) = base.foo()

fun box(): String {
    val callback = MyCallback()
    // a.kt isn't initialized yet, and [MyCallback.call] gets called from the cached library.
    val first = runCallback(callback, 1)
    touch()
    // Here a.kt is already initialized.
    val second = callback.call(2)
    if (first != 3 || second != 4) return "FAIL 1: $first $second"

    val foos = callFoo(Base()) + callFoo(LibDerived()) + callFoo(MainDerived())
    if (foos != 6) return "FAIL 2: $foos"

    val small = libUsesSmall(1)
    if (small != 22) return "FAIL 3: $small"

    return "OK"
}
