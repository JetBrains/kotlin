// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Outer
package test

class Outer {
    error class Nested(val code: Int)

    error object NestedObject

    fun nested(): String | Nested | NestedObject = ""
}
