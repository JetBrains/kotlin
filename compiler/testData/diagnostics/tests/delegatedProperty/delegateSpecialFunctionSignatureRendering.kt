// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-88575

import kotlin.reflect.KProperty

class Missing

class WrongGetValue {
    <!INAPPLICABLE_OPERATOR_MODIFIER!>operator<!> fun getValue(thisRef: Any?, property: KProperty<*>, extra: Int): String = ""
}

class WrongSetValue {
    operator fun getValue(thisRef: Any?, property: KProperty<*>): String = ""
    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {}
}

class Ambiguous {
    operator fun getValue(thisRef: Any?, property: KProperty<*>): String = ""
    operator fun getValue(thisRef: F, property: Any): String = ""
}

class F {
    val missing: String <!DELEGATE_SPECIAL_FUNCTION_MISSING!>by<!> Missing()
    val wrongGetValue: String <!DELEGATE_SPECIAL_FUNCTION_NONE_APPLICABLE!>by<!> WrongGetValue()
    var wrongSetValue: String <!DELEGATE_SPECIAL_FUNCTION_NONE_APPLICABLE!>by<!> WrongSetValue()
    val ambiguous: String <!DELEGATE_SPECIAL_FUNCTION_AMBIGUITY!>by<!> Ambiguous()
}

val topLevelMissing: String <!DELEGATE_SPECIAL_FUNCTION_MISSING!>by<!> Missing()

fun local() {
    val localMissing: String <!DELEGATE_SPECIAL_FUNCTION_MISSING!>by<!> Missing()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, localProperty, nullableType, propertyDeclaration,
propertyDelegate, setter, starProjection, stringLiteral */
