// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +ProhibitUnusedTypeAliasParameters
typealias Test<T, <!UNUSED_TYPEALIAS_PARAMETER_ERROR!>X<!>> = List<T>
typealias Test2<T, <!UNUSED_TYPEALIAS_PARAMETER_ERROR!>X<!>> = Test<T, X>
typealias Test3<T> = List<T>
typealias B<<!UNUSED_TYPEALIAS_PARAMETER_ERROR!>T<!>> = String
typealias Test4<T, <!UNUSED_TYPEALIAS_PARAMETER_ERROR!>X<!>> = List<Test<T, X>>

/* GENERATED_FIR_TAGS: nullableType, typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
