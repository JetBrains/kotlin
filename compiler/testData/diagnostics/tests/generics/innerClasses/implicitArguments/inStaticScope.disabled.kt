// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing

interface Inv<X>
open class Outer<E> {
    inner class Inner

    class Nested : Inv<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>>
    inner class Inner2 : Inv<Inner> // no error
    object Obj : Inv<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>>
}

class Sub : Outer<String>() {
    class Nested : Inv<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>>
    inner class Inner2 : Inv<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>> // no error
    object Obj : Inv<<!OUTER_CLASS_ARGUMENTS_REQUIRED!>Inner<!>>
}

/* GENERATED_FIR_TAGS: classDeclaration, inner, interfaceDeclaration, nestedClass, nullableType, objectDeclaration,
typeParameter */
