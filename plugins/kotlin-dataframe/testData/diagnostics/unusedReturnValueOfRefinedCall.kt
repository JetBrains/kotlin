// RUN_PIPELINE_TILL: FRONTEND
// RETURN_VALUE_CHECKER_MODE: FULL
package org.jetbrains.kotlinx.dataframe

import org.jetbrains.kotlinx.dataframe.annotations.DataSchema
import org.jetbrains.kotlinx.dataframe.api.*

// Unused results of refined calls have to be reported just like unused results of regular calls

@DataSchema
interface Type {
    val a: Int
}

fun test(df: DataFrame<Type>) {
    df.filter { true }
    df.add("b") { 1 }
    df.add { "c" from { 1 } }
    df.rename("a")
    df.rename("a").to("c")
    df.renameToCamelCase()
    df.select { a }
    df.select("a")
    df.convertTo<Type>()
    df.single()
}

fun testUsed(df: DataFrame<Type>): Int {
    val df1 = df.add("b") { 1 }
    return df1.single().b
}
