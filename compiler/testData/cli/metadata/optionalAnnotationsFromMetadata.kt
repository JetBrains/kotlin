@file:OptIn(kotlin.js.ExperimentalJsExport::class)

import kotlin.math.*
import kotlin.js.*
import kotlin.Result.Companion.success

@JsName("test")
@JsExport
fun f(x: Int) = abs(x)

fun g() = success(true)
