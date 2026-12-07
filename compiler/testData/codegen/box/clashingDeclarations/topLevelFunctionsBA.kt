// TARGET_BACKEND: NATIVE
// ^^^ TODO(KT-91417): Support other backends as well.
// NATIVE_STANDALONE
// DISABLE_NATIVE: cacheMode=STATIC_EVERYWHERE
// DISABLE_NATIVE: cacheMode=INCREMENTAL_PER_FILE
// SKIP_IR_DESERIALIZATION_CHECKS
// LANGUAGE: +CompanionBlocks +CompanionExtensions

// ISSUE: KT-91417
// Both `A` and `B` declare the same top-level functions in the same package.
// The declarations from the library that comes first in the list of dependencies of `main` should be used.
// This is true for any place where a function is called: in `main`, in `A` and in `B`.

// MODULE: A
// FILE: lib.kt
package lib

fun simpleFun(): String = "A"
fun callSimpleFunInA(): String = simpleFun()

fun funWithParameter(p: String): String = "A:$p"
fun callFunWithParameterInA(p: String): String = funWithParameter(p)

fun funWithDefaultArgument(p: String = "A"): String = "A:$p"
fun callFunWithDefaultArgumentInA(): String = funWithDefaultArgument()

fun overloadedFun(p: Int): String = "A:Int:$p"
fun overloadedFun(p: String): String = "A:String:$p"
fun callOverloadedFunInA(p: Int): String = overloadedFun(p)
fun callOverloadedFunInA(p: String): String = overloadedFun(p)

fun <T> genericFun(p: T): String = "A:$p"
fun <T> callGenericFunInA(p: T): String = genericFun(p)

fun String.extensionFun(): String = "A:$this"
fun callExtensionFunInA(receiver: String): String = receiver.extensionFun()

context(c: Int)
fun funWithContext(): String = "A:$c"
context(_: Int)
fun callFunWithContextInA(): String = funWithContext()

context(c: Int)
fun String.extensionFunWithContext(): String = "A:$c:$this"
context(_: Int)
fun callExtensionFunWithContextInA(receiver: String): String = receiver.extensionFunWithContext()

companion fun String.companionExtensionFun(): String = "A"
fun callCompanionExtensionFunInA(): String = String.companionExtensionFun()

context(c: Int)
companion fun String.companionExtensionFunWithContext(): String = "A:$c"
context(_: Int)
fun callCompanionExtensionFunWithContextInA(): String = String.companionExtensionFunWithContext()

// MODULE: B
// FILE: lib.kt
package lib

fun simpleFun(): String = "B"
fun callSimpleFunInB(): String = simpleFun()

fun funWithParameter(p: String): String = "B:$p"
fun callFunWithParameterInB(p: String): String = funWithParameter(p)

fun funWithDefaultArgument(p: String = "B"): String = "B:$p"
fun callFunWithDefaultArgumentInB(): String = funWithDefaultArgument()

fun overloadedFun(p: Int): String = "B:Int:$p"
fun overloadedFun(p: String): String = "B:String:$p"
fun callOverloadedFunInB(p: Int): String = overloadedFun(p)
fun callOverloadedFunInB(p: String): String = overloadedFun(p)

fun <T> genericFun(p: T): String = "B:$p"
fun <T> callGenericFunInB(p: T): String = genericFun(p)

fun String.extensionFun(): String = "B:$this"
fun callExtensionFunInB(receiver: String): String = receiver.extensionFun()

context(c: Int)
fun funWithContext(): String = "B:$c"
context(_: Int)
fun callFunWithContextInB(): String = funWithContext()

context(c: Int)
fun String.extensionFunWithContext(): String = "B:$c:$this"
context(_: Int)
fun callExtensionFunWithContextInB(receiver: String): String = receiver.extensionFunWithContext()

companion fun String.companionExtensionFun(): String = "B"
fun callCompanionExtensionFunInB(): String = String.companionExtensionFun()

context(c: Int)
companion fun String.companionExtensionFunWithContext(): String = "B:$c"
context(_: Int)
fun callCompanionExtensionFunWithContextInB(): String = String.companionExtensionFunWithContext()

// MODULE: main(B, A)
// FILE: main.kt
import lib.*

fun check(function: String, expected: String, calledInA: String, calledInB: String, calledInMain: String): String? = when {
    calledInA != expected -> "Fail $function called in A: $calledInA"
    calledInB != expected -> "Fail $function called in B: $calledInB"
    calledInMain != expected -> "Fail $function called in main: $calledInMain"
    else -> null
}

fun box(): String {
    val expected = "B"

    return check(
        function = "simpleFun",
        expected,
        calledInA = callSimpleFunInA(),
        calledInB = callSimpleFunInB(),
        calledInMain = simpleFun()
    ) ?: check(
        function = "funWithParameter",
        "$expected:x",
        calledInA = callFunWithParameterInA("x"),
        calledInB = callFunWithParameterInB("x"),
        calledInMain = funWithParameter("x")
    ) ?: check(
        function = "funWithDefaultArgument",
        "$expected:$expected",
        calledInA = callFunWithDefaultArgumentInA(),
        calledInB = callFunWithDefaultArgumentInB(),
        calledInMain = funWithDefaultArgument()
    ) ?: check(
        function = "overloadedFun(Int)",
        "$expected:Int:1",
        calledInA = callOverloadedFunInA(1),
        calledInB = callOverloadedFunInB(1),
        calledInMain = overloadedFun(1)
    ) ?: check(
        function = "overloadedFun(String)",
        "$expected:String:x",
        calledInA = callOverloadedFunInA("x"),
        calledInB = callOverloadedFunInB("x"),
        calledInMain = overloadedFun("x")
    ) ?: check(
        function = "genericFun",
        "$expected:1",
        calledInA = callGenericFunInA(1),
        calledInB = callGenericFunInB(1),
        calledInMain = genericFun(1)
    ) ?: check(
        function = "extensionFun",
        "$expected:y",
        calledInA = callExtensionFunInA("y"),
        calledInB = callExtensionFunInB("y"),
        calledInMain = "y".extensionFun()
    ) ?: with(42) {
        check(
            function = "funWithContext",
            "$expected:42",
            calledInA = callFunWithContextInA(),
            calledInB = callFunWithContextInB(),
            calledInMain = funWithContext()
        )
    } ?: with(42) {
        check(
            function = "extensionFunWithContext",
            "$expected:42:y",
            calledInA = callExtensionFunWithContextInA("y"),
            calledInB = callExtensionFunWithContextInB("y"),
            calledInMain = "y".extensionFunWithContext()
        )
    } ?: check(
        function = "companionExtensionFun",
        expected,
        calledInA = callCompanionExtensionFunInA(),
        calledInB = callCompanionExtensionFunInB(),
        calledInMain = String.companionExtensionFun()
    ) ?: with(42) {
        check(
            function = "companionExtensionFunWithContext",
            "$expected:42",
            calledInA = callCompanionExtensionFunWithContextInA(),
            calledInB = callCompanionExtensionFunWithContextInB(),
            calledInMain = String.companionExtensionFunWithContext()
        )
    } ?: "OK"
}
