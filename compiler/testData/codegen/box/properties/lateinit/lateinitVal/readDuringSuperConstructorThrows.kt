// LANGUAGE: +LateinitVals
// WITH_STDLIB
// DISABLE_IR_VISIBILITY_CHECKS: NATIVE, WASM_JS, WASM_WASI
// ^ UninitializedPropertyAccessException is internal on Native and Wasm

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

import kotlin.UninitializedPropertyAccessException

abstract class Base {
    val observed: String = observe()

    abstract fun observe(): String
}

class Derived : Base() {
    lateinit val value: String?

    override fun observe(): String =
        try {
            "FAIL: read ${value}"
        } catch (e: UninitializedPropertyAccessException) {
            "OK"
        }
}

fun box(): String = Derived().observed
