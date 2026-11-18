// MODULE: main
// FILE: example/Types.kt
package example

import kotlin.reflect.KFunction1

class Types<T : CharSequence>(val value: T) {
    val function: (T) -> String = { it.toString() }
    val nullableFunction: ((T) -> String)? = null
    val extensionFunction: String.(T) -> Int = { length }
    val suspendFunction: suspend (T) -> Unit = {}
    val namedParametersFunction: (value: T, Int, alias: Alias) -> String = { _, _, _ -> "" }
    val reflectFunction: KFunction1<T, String> = TODO()
    val starProjectedFunction: Function1<*, String> = TODO()
    fun <R : Any> convert(input: R?, block: (T) -> R): R = block(value)
    fun String.extension(other: T): String = this + other
}

typealias Alias = String

typealias FunctionalAlias = String.(text: String) -> Int

typealias ParameterizedAlias<T> = String.(text: T) -> Int
