// CHECK_TYPESCRIPT_DECLARATIONS
// RUN_PLAIN_BOX_FUNCTION
// SKIP_NODE_JS
// IGNORE_BACKEND: JS_IR, JS_IR_ES6
// INFER_MAIN_MODULE
// MODULE: JS_TESTS
// WITH_STDLIB

// FILE: suspend.kt
package foo.suspendCase

// KT-91641
@JsExport
abstract class Base {
    abstract suspend fun value(x: Int = 7): String
}

@JsExport
abstract class Middle : Base() {
    abstract override suspend fun value(x: Int): String
}

@JsExport.Ignore
open class HiddenImplementation : Middle() {
    override suspend fun value(x: Int): String = "OK$x"
}

@JsExport
class InheritedLeaf : HiddenImplementation()

// FILE: plain.kt
package foo.plainCase

@JsExport
abstract class Base {
    abstract fun value(): String
}

@JsExport.Ignore
open class HiddenImplementation : Base() {
    override fun value(): String = "OK"
}

@JsExport
class InheritedLeaf : HiddenImplementation()
