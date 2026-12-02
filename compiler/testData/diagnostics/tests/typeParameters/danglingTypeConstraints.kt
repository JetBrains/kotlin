// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-75375
// FIR_DUMP
// RENDER_DIAGNOSTICS_FULL_TEXT

fun interface TestInterface {
    fun test()
}

class TestClass : TestInterface {
    override fun test() {}
}

inline fun <reified A> A.unusedReceiver() where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : TestInterface {
    A::class
}

fun issueUsage(t: TestClass) {
    t.<!CANNOT_INFER_PARAMETER_TYPE!>unusedReceiver<!>()
    t.<!CANNOT_INFER_PARAMETER_TYPE!>unusedReceiver<!><!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><TestClass><!>()
}

fun noTypeParameters(a: <!UNRESOLVED_REFERENCE!>AA<!>): <!UNRESOLVED_REFERENCE!>AA<!> <!SYNTAX!>where AA : Number<!> {
    val b: <!UNRESOLVED_REFERENCE!>AA<!> = a
    return b
}

fun <T> withTypeParameter(a: AA, t: T): AA where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Number {
    val b: AA = a
    return b
}

fun calls() {
    <!NO_VALUE_FOR_PARAMETER!>noTypeParameters<!>()
    noTypeParameters(1)
    noTypeParameters<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>(1)
    noTypeParameters<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int, String><!>(1)

    withTypeParameter(1, "")
    withTypeParameter<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>(1, "")
    withTypeParameter<String, Int>(1, "")
}

fun <T> twoConstraints(t: T) where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Number, AA : Comparable<AA> {}

fun <T> shadowsClass(t: T) where T : TestInterface, <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>TestInterface<!> : Any {
    t.<!UNRESOLVED_REFERENCE!>test<!>()
}

class C <!SYNTAX!>where AA : Any<!>

class D<T> where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Any {
    fun get(a: AA): AA = a
}

fun classUsages() {
    C()
    C<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>()
    <!CANNOT_INFER_PARAMETER_TYPE!>D<!><!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>()
    D<Int, String>()
    <!CANNOT_INFER_PARAMETER_TYPE!>D<!><!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>().get(1)
}

val <T> T.prop: AA where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Number get() = null!!

fun propertyUsage() {
    1.<!CANNOT_INFER_PARAMETER_TYPE!>prop<!>
    "".<!CANNOT_INFER_PARAMETER_TYPE!>prop<!>
}

interface Base {
    fun <T> member(t: T)
}

<!ABSTRACT_MEMBER_NOT_IMPLEMENTED!>class Impl<!> : Base {
    <!NOTHING_TO_OVERRIDE!>override<!> fun <T> member(t: T) where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Any {}
}

fun <T> conflictingBounds(t: T) where <!INCONSISTENT_TYPE_PARAMETER_BOUNDS, NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : <!FINAL_UPPER_BOUND!>String<!>, AA : <!FINAL_UPPER_BOUND, ONLY_ONE_CLASS_BOUND_ALLOWED!>Int<!> {}

fun <T> arrayBound(t: T) where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER, UPPER_BOUND_CANNOT_BE_ARRAY!>AA<!> : Array<Int> {}

fun <T> cyclicBounds(t: T) where <!CYCLIC_GENERIC_UPPER_BOUND, NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : BB, <!CYCLIC_GENERIC_UPPER_BOUND, NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>BB<!> : AA {}

fun <T> underscore(t: T) where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>_<!> : Any {}

fun localFunction() {
    fun <T> local(a: AA, t: T): AA where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Number = a
    local(1, "")
}

fun <R> localClass(r: R) {
    class Local<T> where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Number {
        fun get(a: AA, t: T, r: R): AA = a
    }
    Local<String, Int>().get(1, "", r)
    <!CANNOT_INFER_PARAMETER_TYPE!>Local<!><!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><String><!>().get(1, "", r)
}

class EmptyTypeParameters<<!SYNTAX!><!>> where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Any

class GenericThrowable<<!SYNTAX!><!>> : Throwable() where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER!>AA<!> : Any

enum class GenericEnum<<!SYNTAX!><!>> where <!NAME_IN_CONSTRAINT_IS_NOT_A_TYPE_PARAMETER, TYPE_PARAMETERS_IN_ENUM!>AA<!> : Any { ENTRY }

/* GENERATED_FIR_TAGS: checkNotNullCall, classDeclaration, classReference, enumDeclaration, enumEntry, funInterface,
funWithExtensionReceiver, functionDeclaration, getter, inline, integerLiteral, interfaceDeclaration, localFunction,
localProperty, nullableType, override, propertyDeclaration, propertyWithExtensionReceiver, reified, stringLiteral,
typeConstraint, typeParameter */
