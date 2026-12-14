// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92575
// ALLOW_KOTLIN_PACKAGE
// LANGUAGE: +MultiPlatformProjects

// FILE: Stdlib.kt
package kotlin

import kotlin.reflect.KClass

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class NumericClass(
    vararg val actualizations: KClass<*>,
)

// FILE: Main.kt

@kotlin.NumericClass(<!NAMED_PARAMETER_NOT_FOUND!>x<!> = Long::class)
expect class NSInteger

fun acceptNSInteger(num: NSInteger) {}

fun requestConversionDuringImplicitTypes() = acceptNSInteger(<!ARGUMENT_TYPE_MISMATCH!>30<!>)

fun main() {
    acceptNSInteger(<!ARGUMENT_TYPE_MISMATCH!>10<!>)
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, classReference, expect, functionDeclaration,
integerLiteral, outProjection, primaryConstructor, propertyDeclaration, starProjection, vararg */
