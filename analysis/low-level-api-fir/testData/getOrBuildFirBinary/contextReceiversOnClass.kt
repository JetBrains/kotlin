// LANGUAGE: +ContextReceivers, -ContextParameters
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: C

class A
class B

context(A, B)
class C
