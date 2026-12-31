// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93455
// FILE: C.java
public class C {
    public static final int ZERO = 0;
    public static final int DIV = 1 / 0;
    public static final int REM = 10 % ZERO;
}

// FILE: test.kt
const val zero = C.ZERO
const val div = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>C.DIV<!>
const val rem = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>C.REM<!>
val plain: Int = C.DIV

/* GENERATED_FIR_TAGS: javaProperty, propertyDeclaration */
