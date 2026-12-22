// RUN_PIPELINE_TILL: FRONTEND
// RETURN_VALUE_CHECKER_MODE: FULL
package org.jetbrains.kotlinx.dataframe

import org.jetbrains.kotlinx.dataframe.api.*

fun unusedReturnValues() {
    val df = dataFrameOf("a" to columnOf(1))

    df.add("n") { 1 }
    df.add { "m" <!RETURN_VALUE_NOT_USED!>from { 1 }<!> }
    df.rename("a").to("c")
    <!RETURN_VALUE_NOT_USED!>df.filter { true }<!>
}

fun usedReturnValues(df: DataFrame<*>): DataFrame<*> {
    val added = df.add("n") { 1 }
    return added
}

fun returnedExpression(df: DataFrame<*>): DataFrame<*> = df.add("n") { 1 }

fun usedInLet(df: DataFrame<*>): DataFrame<*> = df.let { it.add("n") { 1 } }