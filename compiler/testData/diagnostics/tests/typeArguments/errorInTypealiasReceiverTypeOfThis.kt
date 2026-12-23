// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93004
class A

typealias Bad = A<!WRONG_NUMBER_OF_TYPE_ARGUMENTS!><Int><!>

fun lambdaReceiver(f: Bad.() -> Unit) {}

fun use() {
    lambdaReceiver { <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!> }
}

fun Bad.extensionFunction() {
    <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>this<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, functionalType, lambdaLiteral,
thisExpression, typeAliasDeclaration, typeWithExtension */
