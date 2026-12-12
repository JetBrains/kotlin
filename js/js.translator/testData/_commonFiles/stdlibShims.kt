@file:Suppress("KOTLIN_PACKAGE_USAGE")
package kotlin
// The reduced stdlib of the box tests lacks these. The driver of a grouped batch calls them, see GroupedTestsResultProtocol.
// JsAdditionalSourceProvider leaves this file out of the tests using the full stdlib.
// JsAdditionalSourceProvider leaves this file out of the tests using the full stdlib.

fun println(message: String) {
    js("console.log(message)")
}

fun String.replace(oldValue: String, newValue: String): String =
    asDynamic().split(oldValue).join(newValue)
