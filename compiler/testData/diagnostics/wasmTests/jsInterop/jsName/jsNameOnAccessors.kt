// RUN_PIPELINE_TILL: CODEGEN
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88726
// On Wasm, only @JsName on a property defines its JS name.
// @JsName on a property accessor, written directly or with the `get:`/`set:` use-site target, has no effect and is reported.
package foo

external class A {
    // Only on the property: stays allowed
    @JsName("a_") val a: Int

    @property:JsName("b_") var b: Int

    // Only on accessors
    var x: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_x")<!> get
        set

    var y: Int
        get
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("set_y")<!> set

    var z: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_z")<!> get
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("set_z")<!> set

    // On the property and its accessors
    @JsName("v_") val v: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_v")<!> get

    @JsName("m_") var m: Int
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_m")<!> get
        <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("set_m")<!> set

    // Use-site targets
    @property:JsName("p_") <!JS_NAME_ON_PROPERTY_ACCESSOR!>@get:JsName("getP_")<!> val p: Int

    <!JS_NAME_ON_PROPERTY_ACCESSOR!>@get:JsName("getQ_")<!> <!JS_NAME_ON_PROPERTY_ACCESSOR!>@set:JsName("setQ_")<!> var q: Int
}

// Top level
@JsName("aa_") external val aa: Int

external var xx: Int
    <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_xx")<!> get
    set

@JsName("vv_") external val vv: Int
    <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_vv")<!> get

@JsName("mm_") external var mm: Int
    <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("get_mm")<!> get
    <!JS_NAME_ON_PROPERTY_ACCESSOR!>@JsName("set_mm")<!> set

<!JS_NAME_ON_PROPERTY_ACCESSOR!>@get:JsName("getQq_")<!> external var qq: Int
