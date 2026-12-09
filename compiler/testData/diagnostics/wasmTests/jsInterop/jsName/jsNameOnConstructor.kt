// RUN_PIPELINE_TILL: CODEGEN
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88726
// @JsName has no effect on any constructor, primary or secondary, external or not:
// an external class is always instantiated as `new <class JS name>(...)`.
package foo

// Primary constructor
external class A <!JS_NAME_ON_CONSTRUCTOR!>@JsName("A_")<!> constructor()

// Secondary constructors
class B(x: Int) {
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("fromString")<!> constructor(s: String) : this(s.length)
}

external class C(x: Int) {
    <!JS_NAME_ON_CONSTRUCTOR!>@JsName("fromString")<!> constructor(s: String)
}

external class D {
    <!JS_NAME_ON_CONSTRUCTOR!>@JsName("fromInt")<!> constructor(x: Int)
    <!JS_NAME_ON_CONSTRUCTOR!>@JsName("fromString")<!> constructor(s: String)
}
