// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Foo
package test

error class Foo(val code: Int, private val details: String) {
    val description: String get() = details

    fun describe(): Int = code
}
