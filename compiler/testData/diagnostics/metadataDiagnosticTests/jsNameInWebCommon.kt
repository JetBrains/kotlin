// METADATA_TARGET_PLATFORMS: JS, WasmJs
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88726
// @JsName in a source set shared between JS and Wasm/JS: both the JS and the Wasm @JsName checkers run in metadata compilation.
// Overrides and accessors of overriding properties are checked by a single shared checker, so they are reported once.
package foo

// Overrides
open external class A {
    open fun foo(): Int
    open val bar: Int
}

external class B : A {
    <!JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("foo_")<!> override fun foo(): Int
    <!JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("bar_")<!> override val bar: Int
}

// Accessor of an overriding property
external class E : A {
    override val bar: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR, JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("getBar")<!> get
}

// Constructors
external class C <!JS_NAME_ON_CONSTRUCTOR, JS_NAME_ON_PRIMARY_CONSTRUCTOR_PROHIBITED!>@JsName("C_")<!> constructor(x: Int) {
    <!JS_NAME_ON_CONSTRUCTOR!>@JsName("fromString")<!> constructor(s: String)
}

// Accessors
external class D {
    @JsName("a_") val a: Int

    <!JS_NAME_IS_NOT_ON_ALL_ACCESSORS!>var onlyGetter: Int<!>
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("getOnlyGetter")<!> get
        set

    var both: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("getBoth")<!> get
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("setBoth")<!> set

    @JsName("p_") val p: Int
        <!JS_NAME_ON_ACCESSOR_AND_PROPERTY, JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("getP")<!> get
}

// Extension properties
val D.ext: Int
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("getExt")<!> get() = 1

<!JS_NAME_ON_NON_EXTERNAL_DECLARATION, JS_NAME_PROHIBITED_FOR_EXTENSION_PROPERTY!>@JsName("ext2_")<!> val D.ext2: Int get() = 1

// Non-external, non-exported
<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("f_")<!> fun f() = 1

// Exported
@OptIn(ExperimentalJsExport::class)
@JsExport @JsName("g_") fun g() = 1
