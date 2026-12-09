// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88726
// @JsName is prohibited on overrides and on accessors of overriding properties:
// an override uses the JS name of the overridden declaration.
package foo

// @JsName on both the open declaration and the override
open external class A {
    @JsName("foo_") open fun foo(): Int

    @JsName("bar_") open val bar: Int

    open val baz: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("getBaz_")<!> get
}

external class B : A {
    <!JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("foo__")<!> override fun foo(): Int

    <!JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("bar__")<!> override val bar: Int

    override val baz: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR, JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("getBaz__")<!> get
}

// @JsName only on the open declaration
open external class C {
    @JsName("foo_") open fun foo(): Int

    @JsName("bar_") open val bar: Int

    open val baz: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("getBaz_")<!> get
}

external class D : C {
    override fun foo(): Int

    override val bar: Int

    override val baz: Int
}

// @JsName only on the override
open external class E {
    open fun foo(): Int

    open val bar: Int

    open val baz: Int
}

external class F : E {
    <!JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("foo_")<!> override fun foo(): Int

    <!JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("bar_")<!> override val bar: Int

    override val baz: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR, JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("getBaz_")<!> get
}
