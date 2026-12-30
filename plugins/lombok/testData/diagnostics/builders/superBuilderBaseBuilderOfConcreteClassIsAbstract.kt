// ISSUE: KT-92737
// RUN_PIPELINE_TILL: FRONTEND
// FILE: A.java

import lombok.experimental.SuperBuilder;

@SuperBuilder
public class A {
    private String a;
}

// FILE: test.kt

class ASub : A.ABuilder<A, ASub>() {
    override fun build(): A = A.builder().a("made-by-sub").build()

    override fun self(): ASub = this
}

fun test() {
    // Should be error: Lombok always generates the base builder of @SuperBuilder as abstract
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>A.ABuilder<A, ASub>()<!>
}

/* GENERATED_FIR_TAGS: capturedType, classDeclaration, functionDeclaration, javaFunction, javaType, override,
starProjection, stringLiteral, thisExpression */
