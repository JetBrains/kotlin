// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtTypeAlias
// MAIN_FILE_NAME: GenericTypeAliasToUnionKt
package test

error class Foo

typealias Res<T> = List<T> | Foo
