// ISSUE: KT-85456
// LANGUAGE: +FullValueClasses
// TARGET_BACKEND: JS_IR, JS_IR_ES6
// KJS_WITH_FULL_RUNTIME

import kotlin.reflect.createInstance

value class A(val x: Int = 1, val y: Int = 2)
value class B(val x: Int = 3)
inline value class C(val x: Int = 4)

fun box(): String {
    require(A::class.createInstance().x == 1) { "A().x == 1" }
    require(A::class.createInstance().y == 2) { "A().y == 2" }
    require(B::class.createInstance().x == 3) { "B().x == 3" }
    // KT-85456: `createInstance` should work for an inline class with all-default constructor parameters, but it throws.
    // This pins the current behavior; replace it with `require(C::class.createInstance().x == 4)` once the issue is fixed.
    try {
        C::class.createInstance()
        return "Fail: C::class.createInstance() no longer throws; if KT-85456 is fixed, update this test"
    } catch (_: IllegalArgumentException) {
    }

    return "OK"
}
