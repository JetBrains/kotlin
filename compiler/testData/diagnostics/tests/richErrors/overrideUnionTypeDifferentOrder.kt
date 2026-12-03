// ISSUE: KT-92211
// RUN_PIPELINE_TILL: CODEGEN
error class Err
error class Err2

interface I {
    fun foo(x: Int | Err | Err2)
}

class C : I {
    override fun foo(x: Int | Err2 | Err) {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration */
