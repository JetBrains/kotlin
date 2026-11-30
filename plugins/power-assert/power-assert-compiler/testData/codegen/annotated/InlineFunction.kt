// DUMP_KT_IR
// WITH_COROUTINES
// ISSUES: KT-91915

import helpers.*
import kotlin.powerassert.*

@PowerAssert
inline fun inplace0(block: () -> String): String {
    val prefix = block()
    return prefix + "\n" + (PowerAssert.explanation?.toDefaultMessage() ?: "FAIL")
}

@PowerAssert
inline fun inplace1(value: Any, block: () -> String): String {
    val prefix = block()
    return prefix + "\n" + (PowerAssert.explanation?.toDefaultMessage() ?: "FAIL")
}

@PowerAssert
inline fun inplace2(value1: Any, value2: Any, block: () -> String): String {
    val prefix = block()
    return prefix + "\n" + (PowerAssert.explanation?.toDefaultMessage() ?: "FAIL")
}

suspend fun suspendId(value: String): String = value

fun box(): String = runAllOutput(
    "test1" to ::test1,
    "test2" to ::test2,
    "test3" to ::test3,
)

fun test1(): String {
    val x = "hello"
    return runBlocking {
        inplace0 {
            suspendId(x)
        }
    }
}

fun test2(): String {
    val x = "hello"
    return runBlocking {
        inplace1(x) {
            suspendId(x)
        }
    }
}

fun test3(): String {
    val x = "hello"
    val y = "world"
    return runBlocking {
        inplace2(x, y) {
            suspendId(y)
        }
    }
}
