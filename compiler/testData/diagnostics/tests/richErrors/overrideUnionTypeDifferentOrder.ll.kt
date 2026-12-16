// LL_FIR_DIVERGENCE
// No ACCIDENTAL_OVERRIDE from JVM backend in LL tests
// LL_FIR_DIVERGENCE
// ISSUE: KT-92211
// RUN_PIPELINE_TILL: CODEGEN
// FILE: J.java
public interface J<T> {
    void foo(T t);
}
// FILE: test.kt
error class Err
error class Err2

interface I {
    fun foo(x: Int | Err | Err2)
}

class C : I {
    override fun foo(x: Int | Err2 | Err) {}
}

class C2 : J<Int | Err | Err2> {
    override fun foo(x: Int | Err2 | Err) {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration */
