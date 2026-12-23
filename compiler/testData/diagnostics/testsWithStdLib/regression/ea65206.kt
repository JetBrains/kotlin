// RUN_PIPELINE_TILL: FRONTEND
class A {
    val x = arrayListOf<(A<<!SYNTAX!><!>>) -> Unit>()

    // Here we got an exception during type comparison
    fun foo(){
        x.add <!WRONG_NUMBER_OF_TYPE_ARGUMENTS!>{}<!>
    }

}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, functionalType, lambdaLiteral, propertyDeclaration */
