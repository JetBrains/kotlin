// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// LANGUAGE_FEATURE_TOGGLED: LateinitVals

object Delegate {
    operator fun getValue(instance: Any?, property: Any) : String = ""
    operator fun setValue(instance: Any?, property: Any, value: String) {}
}

<!UNSUPPORTED_FEATURE!>lateinit<!> val test: Int
<!INAPPLICABLE_LATEINIT_MODIFIER, UNSUPPORTED_FEATURE!>lateinit<!> val kest by Delegate

<!UNSUPPORTED_FEATURE!>lateinit<!> val good: String

class A {
    <!INAPPLICABLE_LATEINIT_MODIFIER, UNSUPPORTED_FEATURE!>lateinit<!> val fest = "10"
    <!UNSUPPORTED_FEATURE!>lateinit<!> val mest: String
    <!UNSUPPORTED_FEATURE!>lateinit<!> val xest: String?
    <!UNSUPPORTED_FEATURE!>lateinit<!> val nest: Int
    <!UNSUPPORTED_FEATURE!>lateinit<!> val west: Char
    <!UNSUPPORTED_FEATURE!>lateinit<!> val qest: Boolean
    <!UNSUPPORTED_FEATURE!>lateinit<!> val aest: Short
    <!UNSUPPORTED_FEATURE!>lateinit<!> val hest: Byte
    <!UNSUPPORTED_FEATURE!>lateinit<!> val jest: Long
    <!INAPPLICABLE_LATEINIT_MODIFIER, UNSUPPORTED_FEATURE!>lateinit<!> val dest: String
        get() = "KEKER"
}

class B<T> {
    <!UNSUPPORTED_FEATURE!>lateinit<!> val best: T
}

class C<K : Any> {
    <!UNSUPPORTED_FEATURE!>lateinit<!> val pest: K
    <!UNSUPPORTED_FEATURE!>lateinit<!> val vest: K?
}

abstract class Abstract {
    abstract <!INAPPLICABLE_LATEINIT_MODIFIER, UNSUPPORTED_FEATURE!>lateinit<!> val foo: String
}

open class Base {
    open <!UNSUPPORTED_FEATURE!>lateinit<!> val foo: String
    open <!UNSUPPORTED_FEATURE!>lateinit<!> val bar: String
    open val baz: String
        get() = ""
}

class Derived : Base() {
    override <!UNSUPPORTED_FEATURE!>lateinit<!> val foo: String
    override <!LATEINIT_VAL_OVERRIDDEN_BY_VAL!>val<!> bar: String = ""
    override <!UNSUPPORTED_FEATURE!>lateinit<!> val baz: String
}

fun rest() {
    <!INAPPLICABLE_LATEINIT_MODIFIER!>lateinit<!> val i: Int
    <!INAPPLICABLE_LATEINIT_MODIFIER!>lateinit<!> val a: A
    <!INAPPLICABLE_LATEINIT_MODIFIER, INAPPLICABLE_LATEINIT_MODIFIER!>lateinit<!> val b: B<String> = B()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, getter, lateinit, localProperty, nullableType,
objectDeclaration, operator, propertyDeclaration, propertyDelegate, stringLiteral, typeConstraint, typeParameter */
