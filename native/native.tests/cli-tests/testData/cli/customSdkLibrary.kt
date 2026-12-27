@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

package example

@kotlin.native.DefinedInSdk
external fun message(name: String?, value: Int): String

fun invokeProvider(): String = ::message.invoke(null, 42)
