// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91123
// FILE: UtilityClassExample.java

import lombok.experimental.UtilityClass;

@UtilityClass
public class UtilityClassExample {
    int defaultField = 1;
    final int CONSTANT = 5;
    public int twice(int x) { return x * 2; }
}

// FILE: main.kt

fun foo() {
    // They become static, should be allowed
    UtilityClassExample.defaultField
    UtilityClassExample.CONSTANT

    // twice becomes static, should be allowed
    UtilityClassExample.twice(21)

    // It cannot be instantiated, should have INVISIBLE_REFERENCE
    // It becomes final, should have FINAL_SUPERTYPE
    class Subclass : <!FINAL_SUPERTYPE, INVISIBLE_REFERENCE!>UtilityClassExample<!>()

    // It cannot be instantiated, should have INVISIBLE_REFERENCE
    <!INVISIBLE_REFERENCE!>UtilityClassExample<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, javaFunction, javaProperty, javaType,
localClass */
