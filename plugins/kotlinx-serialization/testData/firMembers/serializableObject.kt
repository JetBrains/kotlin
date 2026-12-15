// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB
// DUMP_IR

import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
object FooBar

fun box(): String {
    val encoded = Json.encodeToString(FooBar.serializer(), FooBar)
    if (encoded != "{}") return encoded
    val decoded = Json.decodeFromString(FooBar.serializer(), encoded)
    if (decoded !== FooBar) return "Incorrect object instance"
    return "OK"
}

/* GENERATED_FIR_TAGS: equalityExpression, functionDeclaration, ifExpression, localProperty, objectDeclaration,
propertyDeclaration, stringLiteral */
