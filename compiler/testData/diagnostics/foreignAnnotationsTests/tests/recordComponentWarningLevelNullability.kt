// JDK_KIND: FULL_JDK_17
// ISSUE: KT-92815
// LANGUAGE: -ReportMissingDiagnosticsOnJavaDeclarations

// FILE: R.java
public record R(@org.jetbrains.annotations.Nullable String strict, @androidx.annotation.RecentlyNullable String warning) {}

// FILE: main.kt
fun test(r: R) {
    <!RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS!>r.strict()<!>.length
    <!RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS!>r.warning()<!>.length
}
