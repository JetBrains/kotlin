// JDK_KIND: FULL_JDK_17
// ISSUE: KT-92815
// LANGUAGE: -ReportMissingDiagnosticsOnJavaDeclarations
// JSR305_GLOBAL_REPORT: strict

// FILE: NonNullMethods.java
import java.lang.annotation.*;
import javax.annotation.meta.TypeQualifierDefault;

@javax.annotation.Nonnull
@TypeQualifierDefault(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface NonNullMethods {}

// FILE: R.java
public record R(@NonNullMethods String s) {}

// FILE: main.kt
fun test(r: R) {
    <!SENSELESS_COMPARISON!>r.s() == null<!>
}
