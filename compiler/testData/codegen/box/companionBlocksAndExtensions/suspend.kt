// LANGUAGE: +CompanionBlocks +CompanionExtensions
// DUMP_KLIB_ABI: DEFAULT
// KLIB_ABI_DUMP_EXCLUDED_PACKAGES: helpers
// WITH_COROUTINES


import helpers.*
import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*

fun builder(c: suspend () -> Unit) {
    c.startCoroutine(EmptyContinuation)
}

class A {
    companion {
        fun foo() = suspend { "O" }
    }
}
suspend companion fun A.bar() = { "K" }

fun box(): String {
    var res: String = ""
    builder {
        res =  A.foo()() + A.bar()()
    }
    return res
}
