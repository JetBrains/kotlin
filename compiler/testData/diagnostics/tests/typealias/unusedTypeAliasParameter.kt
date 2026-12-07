// RUN_PIPELINE_TILL: CODEGEN
// DIAGNOSTICS: +UNUSED_TYPEALIAS_PARAMETER_WARNING
typealias Test<T, <!UNUSED_TYPEALIAS_PARAMETER_WARNING!>X<!>> = List<T>
typealias Test2<T, <!UNUSED_TYPEALIAS_PARAMETER_WARNING!>X<!>> = Test<T, X>
typealias Test3<T> = List<T>
typealias B<<!UNUSED_TYPEALIAS_PARAMETER_WARNING!>T<!>> = String
typealias Test4<T, <!UNUSED_TYPEALIAS_PARAMETER_WARNING!>X<!>> = List<Test<T, X>>

/* GENERATED_FIR_TAGS: nullableType, typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
