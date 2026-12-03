// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88726
// On Wasm, @JsName on a non-external, non-exported declaration has no effect: the declaration is compiled to Wasm,
// and no JS name is ever generated for it. Extensions can't be external, so @JsName on them never has an effect.
@file:OptIn(ExperimentalJsExport::class)

package foo

// Top level
<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("topLevelFun_")<!> fun topLevelFun() = 1

<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("topLevelVal_")<!> val topLevelVal = 1

var topLevelVar: Int
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("getTopLevelVar_")<!> get() = 1
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("setTopLevelVar_")<!> set(value) {}

<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("TopLevelClass_")<!> class TopLevelClass

// Class members
open class A <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("A_")<!> constructor(x: Int) {
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("fromString")<!> constructor(s: String) : this(s.length)

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("foo_")<!> fun foo() = 1

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("bar_")<!> open val bar = 1

    var baz: Int
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("getBaz_")<!> get() = 1
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("setBaz_")<!> set(value) {}

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("Nested_")<!> class Nested {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("nestedFoo_")<!> fun nestedFoo() = 1

        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("DeeplyNested_")<!> class DeeplyNested {
            <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("deeplyNestedFoo_")<!> fun deeplyNestedFoo() = 1
        }
    }

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("Inner_")<!> inner class Inner {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("innerFoo_")<!> fun innerFoo() = 1
    }

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("NestedObject_")<!> object NestedObject {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("nestedObjectFoo_")<!> fun nestedObjectFoo() = 1
    }

    companion object {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("companionFoo_")<!> fun companionFoo() = 1

        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("companionVal_")<!> val companionVal = 1
    }
}

class B : A(1) {
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION, JS_NAME_PROHIBITED_FOR_OVERRIDE!>@JsName("bar__")<!> override val bar = 2
}

// Objects and interfaces
<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("TopLevelObject_")<!> object TopLevelObject {
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("objectFoo_")<!> fun objectFoo() = 1

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("ObjectNested_")<!> class ObjectNested {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("objectNestedFoo_")<!> fun objectNestedFoo() = 1
    }
}

<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("I_")<!> interface I {
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("abstractFoo_")<!> fun abstractFoo(): Int

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("defaultFoo_")<!> fun defaultFoo() = 1

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("abstractVal_")<!> val abstractVal: Int
}

// Enums
<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("E_")<!> enum class E {
    ENTRY {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("entryFoo_")<!> fun entryFoo() = 1
    };

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("enumFoo_")<!> fun enumFoo() = 1
}

// Extensions
<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("extFun_")<!> fun A.extFun() = 1

val A.extVal: Int
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("getExtVal_")<!> get() = 1

<!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("extVal2_")<!> val A.extVal2: Int get() = 1

var A.extVar: Int
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("getExtVar_")<!> get() = 1
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("setExtVar_")<!> set(value) {}

// Local declarations
fun locals(): Int {
    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("localFun_")<!> fun localFun() = 1

    <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("LocalClass_")<!> class LocalClass {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("localClassFoo_")<!> fun localClassFoo() = 1
    }

    val anonymous = object {
        <!JS_NAME_ON_NON_EXTERNAL_DECLARATION!>@JsName("anonymousFoo_")<!> fun anonymousFoo() = 1
    }

    return localFun() + LocalClass().localClassFoo() + anonymous.anonymousFoo()
}

// Valid: on exported declarations @JsName sets the exported name, so these must stay unreported
@JsExport @JsName("exportedFun_") fun exportedFun() = 1
