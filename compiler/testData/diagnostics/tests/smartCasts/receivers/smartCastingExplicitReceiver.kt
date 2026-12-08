// RUN_PIPELINE_TILL: CODEGEN
// DUMP_CFG
// IGNORE_CONTEXT_COLLECTOR_CONSISTENCY: KT-92240
interface I

class C : I {
    fun I.foo() = "ret"
}

fun I.bar() {
    (this as C).foo()
}

/* GENERATED_FIR_TAGS: asExpression, classDeclaration, funWithExtensionReceiver, functionDeclaration,
interfaceDeclaration, smartcast, stringLiteral, thisExpression */
