// ISSUE: KT-87009
// IGNORE_KLIB_RUNTIME_ERRORS_WITH_CUSTOM_SECOND_STAGE: JS,Wasm-JS:2.5
// ^^^ Not a forward compatibility breach, but an effect of the regression test added for KT-87009:
//     K/JS and K/Wasm backends 2.5.0 rethrow the original exception of a failed object initializer.
//     The test fails the same way when both stages are 2.5.0.
//     With 2.4.0 the test is not run: its stdlib has no `ExceptionInInitializerError` and `NoClassDefFoundError` yet
//     (only in 2.5.0-Beta1, see KT-57134), and errors of the frontend at an older language version are ignored. Fixed in 2.5.20.
// DISABLE_IR_VISIBILITY_CHECKS: ANY
// FULL_JDK

package foo

object O {
    val never: Nothing = run { throw IllegalStateException("O.never") }
    fun foo() {}
}

class MyError(message: String) : Error(message)

object ThrowsMyErrorObject {
    val never: Nothing = run { throw MyError("ThrowsMyErrorObject.never") }
    fun foo() {}
}

fun box(): String {
    @Suppress("INVISIBLE_REFERENCE")
    try {
        O.foo()
        return "FAIL 6.1: should throw"
    } catch (e: ExceptionInInitializerError) {
        val cause = e.cause
        if (cause !is IllegalStateException) return "FAIL 6.2: cause must be IllegalStateException, was ${cause?.let { it::class }}"
        if (cause.message != "O.never") return "FAIL 6.3: message must be 'O.never', was '${cause.message}'"
        if (e.message != null) return "FAIL 6.4: message must be null, got ${e.message}"
    }

    @Suppress("INVISIBLE_REFERENCE")
    try {
        O.foo()
        return "FAIL 7.1: should throw"
    } catch (e: NoClassDefFoundError) {
        if (BACKEND_UNDER_TEST != "ANDROID") {
            val expectedMessage = when (BACKEND_UNDER_TEST) {
                "JS_IR", "JS_IR_ES6" -> "Could not initialize class O"
                else -> "Could not initialize class foo.O"
            }
            if (e.message != expectedMessage) return "FAIL 7.2: message must be '$expectedMessage', was '${e.message}'"
        }
    }

    try {
        ThrowsMyErrorObject.foo()
        return "FAIL 10.1: should throw"
    } catch (e: MyError) {
        if (e.cause != null) return "FAIL 10.2: cause must be null, got ${e.cause}"
        if (e.message != "ThrowsMyErrorObject.never") return "FAIL 10.3: message must be 'ThrowsMyErrorObject.never', was '${e.message}'"
    }

    @Suppress("INVISIBLE_REFERENCE")
    try {
        ThrowsMyErrorObject.foo()
        return "FAIL 11.1: should throw"
    } catch (e: NoClassDefFoundError) {
        if (BACKEND_UNDER_TEST != "ANDROID") {
            val expectedMessage = when (BACKEND_UNDER_TEST) {
                "JS_IR", "JS_IR_ES6" -> "Could not initialize class ThrowsMyErrorObject"
                else -> "Could not initialize class foo.ThrowsMyErrorObject"
            }
            if (e.message != expectedMessage) return "FAIL 11.3: message must be '$expectedMessage', was '${e.message}'"
        }
    }

    return "OK"
}
