// LANGUAGE: +LateinitVals
// WITH_STDLIB
// DISABLE_IR_VISIBILITY_CHECKS: NATIVE, WASM_JS, WASM_WASI
// ^ UninitializedPropertyAccessException is internal on Native and Wasm

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

import kotlin.UninitializedPropertyAccessException

class Holder<T> {
    lateinit val text: String
    lateinit val nullable: String?
    lateinit val number: Int
    lateinit val generic: T
}

lateinit val topLevel: String?

fun earlyReadFailure(description: String, read: () -> Any?): String? {
    try {
        read()
    } catch (e: UninitializedPropertyAccessException) {
        return null
    }
    return "FAIL: reading $description before assignment did not throw"
}

fun box(): String {
    val holder = Holder<String?>()
    earlyReadFailure("text") { holder.text }?.let { return it }
    earlyReadFailure("nullable") { holder.nullable }?.let { return it }
    earlyReadFailure("number") { holder.number }?.let { return it }
    earlyReadFailure("generic") { holder.generic }?.let { return it }
    earlyReadFailure("topLevel") { topLevel }?.let { return it }
    return "OK"
}
