// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92805
// LANGUAGE_FEATURE_TOGGLED: ReportMissingDiagnosticsOnJavaDeclarations

// FILE: E.java
@kotlin.RequiresOptIn
public @interface E {}

// FILE: R.java
public record R(int marked, int unmarked) {
    @E
    public int marked() { return marked; }
}

// FILE: test.kt
fun test(r: R) {
    r.<!OPT_IN_USAGE_ERROR!>marked<!>()
    r.<!OPT_IN_USAGE_ERROR!>marked<!>
    r.unmarked()
    r.unmarked
}

/* GENERATED_FIR_TAGS: functionDeclaration, javaFunction, javaProperty, javaType */
