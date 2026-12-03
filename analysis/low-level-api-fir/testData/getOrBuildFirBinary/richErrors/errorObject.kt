// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtObjectDeclaration
// MAIN_FILE_NAME: Bar
package test

error object Bar {
    fun describe(): String = "Bar"
}
