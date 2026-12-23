// RUN_PIPELINE_TILL: CODEGEN
// RETURN_VALUE_CHECKER_MODE: FULL
package org.jetbrains.kotlinx.dataframe

import org.jetbrains.kotlinx.dataframe.annotations.*
import org.jetbrains.kotlinx.dataframe.api.*

@Refine
@Interpretable("Add")
fun <T, R> DataFrame<T>.mustUseAdd(name: String, infer: Infer = Infer.Nulls, expression: AddExpression<T, R>): DataFrame<T> = TODO()

@Refine
@Interpretable("Add")
@IgnorableReturnValue
fun <T, R> DataFrame<T>.ignorableAdd(name: String, infer: Infer = Infer.Nulls, expression: AddExpression<T, R>): DataFrame<T> = TODO()

@Refine
@Interpretable("DataFrameGenerator")
fun mustUseGenerate(size: Int, body: CreateDataFrameDsl<Int>.() -> Unit): DataFrame<Any> = TODO()

fun unusedReturnValuesOfSourceFunctions() {
    val df = dataFrameOf("a" to columnOf(1))

    df.<!RETURN_VALUE_NOT_USED!>mustUseAdd<!>("n") { 1 }
    <!RETURN_VALUE_NOT_USED!>mustUseGenerate<!>(1) { "n" from { it } }
    df.ignorableAdd("n") { 1 }

    val used = df.mustUseAdd("n") { 1 }
    used.n
    df.let { it.mustUseAdd("n") { 1 } }.n
}

fun unusedReturnValues() {
    val df = dataFrameOf("a" to columnOf(1))

    df.<!RETURN_VALUE_NOT_USED!>add<!>("n") { 1 }
    df.<!RETURN_VALUE_NOT_USED!>add<!> { "m" from { 1 } }
    df.rename("a").<!RETURN_VALUE_NOT_USED!>to<!>("c")
    df.<!RETURN_VALUE_NOT_USED!>filter<!> { true }
}

fun usedReturnValues(df: DataFrame<*>): DataFrame<*> {
    val added = df.add("n") { 1 }
    return added
}

fun returnedExpression(df: DataFrame<*>): DataFrame<*> = df.add("n") { 1 }

fun usedInLet(df: DataFrame<*>): DataFrame<*> = df.let { it.add("n") { 1 } }

/* GENERATED_FIR_TAGS: additiveExpression, andExpression, classDeclaration, elvisExpression, equalityExpression,
funWithExtensionReceiver, functionDeclaration, functionalType, ifExpression, inProjection, integerLiteral,
interfaceDeclaration, isExpression, lambdaLiteral, localClass, localProperty, nullableType, primaryConstructor,
propertyDeclaration, reified, samConversion, sealed, smartcast, starProjection, stringLiteral, thisExpression,
typeParameter, typeWithExtension, whenExpression, whenWithSubject */