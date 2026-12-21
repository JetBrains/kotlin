// RUN_PIPELINE_TILL: FRONTEND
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
    r.nullable()<!UNSAFE_CALL!>.<!>length
    r.nullable<!UNSAFE_CALL!>.<!>length
    r.notNull()<!UNNECESSARY_SAFE_CALL!>?.<!>length
    r.notNull<!UNNECESSARY_SAFE_CALL!>?.<!>length
    val s: String = r.<!INITIALIZER_TYPE_MISMATCH!>nullable<!>()
    generic.value()<!UNSAFE_CALL!>.<!>length
}

fun deprecations(r: R, k: KotlinDeprecated) {
    r.<!DEPRECATION!>deprecated<!>()
    r.<!DEPRECATION!>deprecated<!>
    k.<!DEPRECATION_ERROR!>error<!>()
    k.<!DEPRECATION_ERROR!>error<!>
    k.<!UNRESOLVED_REFERENCE!>hidden<!>()
    k.<!UNRESOLVED_REFERENCE!>hidden<!>
}

fun explicitAccessor(e: ExplicitAccessor) {
    e.s().length
}

/* GENERATED_FIR_TAGS: flexibleType, functionDeclaration, javaFunction, javaProperty, javaType, localProperty,
nullableType, propertyDeclaration, safeCall */
