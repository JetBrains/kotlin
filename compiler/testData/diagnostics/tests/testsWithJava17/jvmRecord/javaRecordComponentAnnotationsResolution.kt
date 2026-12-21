// RUN_PIPELINE_TILL: FRONTEND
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
fun implicitType(r: R) = r.<!OPT_IN_USAGE_ERROR!>function<!>()

val implicitTypeProperty = R(1, 2, 3).<!OPT_IN_USAGE_ERROR!>nested<!>()

fun callsImplicitType(r: R) = implicitTypeOfOther(r)

fun implicitTypeOfOther(r: R) = r.<!OPT_IN_USAGE_ERROR!>nested<!>

fun explicitType(r: R): Int = r.<!OPT_IN_USAGE_ERROR!>function<!>() + r.field() + r.<!OPT_IN_USAGE_ERROR!>nested<!>()

/* GENERATED_FIR_TAGS: additiveExpression, annotationDeclaration, functionDeclaration, integerLiteral, javaFunction,
javaProperty, javaType, propertyDeclaration */
