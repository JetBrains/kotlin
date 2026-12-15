// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-88456
// WITH_STDLIB
// RENDER_DIAGNOSTICS_FULL_TEXT

// FILE: JavaApi.java
public class JavaApi {
    @java.lang.Deprecated
    @kotlin.Deprecated(message = "Custom Kotlin deprecation")
    public void javaFirst() {}

    @kotlin.Deprecated(message = "Custom Kotlin deprecation")
    @java.lang.Deprecated
    public void kotlinFirst() {}
}

// FILE: test.kt
fun test(api: JavaApi) {
    api.<!DEPRECATION!>javaFirst<!>()
    api.<!DEPRECATION!>kotlinFirst<!>()
}

/* GENERATED_FIR_TAGS: functionDeclaration, javaFunction, javaType */
