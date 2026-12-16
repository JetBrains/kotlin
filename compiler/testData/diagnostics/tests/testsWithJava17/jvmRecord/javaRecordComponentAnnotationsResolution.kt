// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB
// ISSUE: KT-92810
// LANGUAGE: +ReportMissingDiagnosticsOnJavaDeclarations

// MODULE: lib
// FILE: markers.kt
package lib

@RequiresOptIn
@Target(AnnotationTarget.FUNCTION)
annotation class FunctionMarker

@RequiresOptIn
@Target(AnnotationTarget.FIELD)
annotation class FieldMarker

// MODULE: main(lib)
// FILE: R.java
import lib.*;

public record R(@FunctionMarker int function, @FieldMarker int field, @R.Nested int nested) {
    @kotlin.RequiresOptIn
    public @interface Nested {}
}

// FILE: main.kt
fun implicitType(r: R) = r.function()

val implicitTypeProperty = R(1, 2, 3).nested()

fun callsImplicitType(r: R) = implicitTypeOfOther(r)

fun implicitTypeOfOther(r: R) = r.nested

fun explicitType(r: R): Int = r.function() + r.field() + r.nested()

/* GENERATED_FIR_TAGS: additiveExpression, annotationDeclaration, functionDeclaration, integerLiteral, javaFunction,
javaProperty, javaType, propertyDeclaration */
