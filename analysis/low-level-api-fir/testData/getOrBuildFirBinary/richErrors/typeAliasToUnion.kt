// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtTypeAlias
// MAIN_FILE_NAME: TypeAliasToUnionKt
package test

error class Foo

error class Bar

typealias Errs = Foo | Bar
