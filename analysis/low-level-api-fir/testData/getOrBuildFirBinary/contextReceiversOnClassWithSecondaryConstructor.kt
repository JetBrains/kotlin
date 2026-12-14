// LANGUAGE: +ContextReceivers, -ContextParameters
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtSecondaryConstructor
// MAIN_FILE_NAME: C

class A

context(A)
class C {
    constructor(i: Int)
}
