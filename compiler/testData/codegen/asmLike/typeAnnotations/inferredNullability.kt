// ISSUE: KT-69491
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

// FILE: annotations.kt
package org.jetbrains.annotations

// Have to use these stubs, as the test classpath provides annotations 13.0, which lacks TYPE_USE.
@Target(AnnotationTarget.TYPE)
@Retention(AnnotationRetention.BINARY)
annotation class Nullable

@Target(AnnotationTarget.TYPE)
@Retention(AnnotationRetention.BINARY)
annotation class NotNull

// FILE: jspecify.kt
package org.jspecify.annotations

@Target(AnnotationTarget.TYPE)
annotation class Nullable

@Target(AnnotationTarget.TYPE)
annotation class NonNull

// FILE: inferredNullability.kt
import org.jetbrains.annotations.NotNull
import org.jetbrains.annotations.Nullable

fun nullable(): @Nullable String? = "OK"
val nonNull: @NotNull String = "OK"

// The inferred type is non-null, but the source type carries @Nullable.
var asserted = nullable()!!
fun elvis() = nullable() ?: ""
fun requireNonNull() = requireNotNull(nullable())

fun smartCast(value: @Nullable String?) = if (value == null) error("null") else value

fun contract(value: @Nullable String?) = run {
    require(value != null)
    value
}

// The inferred type is nullable, but the source type carries @NotNull.
fun conditional(flag: Boolean) = if (flag) nonNull else null
fun safeCall(value: String?) = value?.let { nonNull }

// Both directions also apply to JSpecify type-use annotations.
fun jspecifyNullable(value: @org.jspecify.annotations.Nullable String?) = value!!
fun jspecifyNonNull(value: @org.jspecify.annotations.NonNull String, flag: Boolean) = if (flag) value else null

// Preserve type-use annotations that agree with the inferred nullability.
fun inferredNullable() = nullable()
fun inferredNonNull() = nonNull

// Preserve explicitly written annotations even when they contradict Kotlin nullability.
fun explicitNonNull(): @Nullable String = "OK"
var explicitNullable: @NotNull String? = null

// The nullability of an unconstrained type parameter is unknown.
fun <T> unconstrained(value: @Nullable T) = value

// The nullability on the List says nothing about its type arguments.
fun nested(values: List<@Nullable String?>?) = values!!

// The JVM representation is nullable even though the wrapper is non-null.
@JvmInline
value class Box(val value: @Nullable String?)

fun annotatedBox(): @NotNull Box = Box(null)
fun inferredBox() = annotatedBox()
