// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions
open class C<T> { inner class U }
companion fun C.a1() {
    val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>U?<!> = null

    class Local {
        val x: <!OUTER_CLASS_ARGUMENTS_REQUIRED!>U?<!> = null
    }

    class Local2 : C<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>U<!>>()
}

class D : C<String>()
companion fun D.a2() { val x: <!UNRESOLVED_REFERENCE!>U<!>? = null }

class NonGeneric { inner class U { fun foo() {} } }
companion fun NonGeneric.a3() { val x: U? = null }

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, inner, localProperty,
nullableType, propertyDeclaration, typeParameter */
