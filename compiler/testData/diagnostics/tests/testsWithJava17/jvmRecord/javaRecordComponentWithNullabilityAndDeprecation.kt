// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92815
// LANGUAGE: +ReportMissingDiagnosticsOnJavaDeclarations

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
    r.nullable().length
    r.nullable.length
    r.notNull()?.length
    r.notNull?.length
    val s: String = r.nullable()
    generic.value().length
}

fun deprecations(r: R, k: KotlinDeprecated) {
    r.deprecated()
    r.deprecated
    k.error()
    k.error
    k.hidden()
    k.hidden
}

fun explicitAccessor(e: ExplicitAccessor) {
    e.s().length
}

/* GENERATED_FIR_TAGS: flexibleType, functionDeclaration, javaFunction, javaProperty, javaType, localProperty,
nullableType, propertyDeclaration, safeCall */
