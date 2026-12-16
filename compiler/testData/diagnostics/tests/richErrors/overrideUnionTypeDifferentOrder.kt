// ISSUE: KT-92211
// RUN_PIPELINE_TILL: FRONTEND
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

<!ABSTRACT_MEMBER_NOT_IMPLEMENTED!>class C<!> : I {
    <!NOTHING_TO_OVERRIDE!>override<!> fun foo(x: Int | Err2 | Err) {}
}

class C2 : J<Int | Err | Err2> {
    override fun foo(x: Int | Err2 | Err) {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, interfaceDeclaration */
