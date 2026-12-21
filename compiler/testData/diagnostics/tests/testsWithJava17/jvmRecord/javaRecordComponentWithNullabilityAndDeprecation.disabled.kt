// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92815
// LANGUAGE_FEATURE_TOGGLED: ReportMissingDiagnosticsOnJavaDeclarations

// FILE: R.java
import org.jetbrains.annotations.*;

public record R(@Nullable String nullable, @NotNull String notNull, @Deprecated int deprecated) {}

// FILE: KotlinDeprecated.java
public record KotlinDeprecated(
    @kotlin.Deprecated(message = "error", level = kotlin.DeprecationLevel.ERROR) int error,
    @kotlin.Deprecated(message = "hidden", level = kotlin.DeprecationLevel.HIDDEN) int hidden
) {}

// FILE: Generic.java
import org.jetbrains.annotations.*;

public record Generic<T>(@Nullable T value) {}

// FILE: ExplicitAccessor.java
import org.jetbrains.annotations.*;

public record ExplicitAccessor(@Nullable String s) {
    public String s() { return s; }
}

// FILE: test.kt
fun nullability(r: R, generic: Generic<String>) {
    <!RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS!>r.nullable()<!>.length
    <!RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS!>r.nullable<!>.length
    r.notNull()<!UNNECESSARY_SAFE_CALL!>?.<!>length
    r.notNull<!UNNECESSARY_SAFE_CALL!>?.<!>length
    val s: String = <!TYPE_MISMATCH_BASED_ON_JAVA_ANNOTATIONS!>r.nullable()<!>
    <!RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS!>generic.value()<!>.length
}

fun deprecations(r: R, k: KotlinDeprecated) {
    r.<!DEPRECATION!>deprecated<!>()
    r.<!DEPRECATION!>deprecated<!>
    k.<!DEPRECATION_ERROR_MIGRATION_PERIOD_WARNING!>error<!>()
    k.<!DEPRECATION_ERROR_MIGRATION_PERIOD_WARNING!>error<!>
    k.<!DEPRECATION_ERROR_MIGRATION_PERIOD_WARNING!>hidden<!>()
    k.<!DEPRECATION_ERROR_MIGRATION_PERIOD_WARNING!>hidden<!>
}

fun explicitAccessor(e: ExplicitAccessor) {
    e.s().length
}

/* GENERATED_FIR_TAGS: flexibleType, functionDeclaration, javaFunction, javaProperty, javaType, localProperty,
nullableType, propertyDeclaration, safeCall */
