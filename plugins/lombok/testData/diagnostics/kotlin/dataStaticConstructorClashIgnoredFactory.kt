// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB

import lombok.*

@Data(staticConstructor = "of")
class DataWithVarargAndSameSignature(vararg val items: String) {
    companion object {
        fun of(vararg items: String): DataWithVarargAndSameSignature = DataWithVarargAndSameSignature(*items)
    }
}

fun test() {
    DataWithVarargAndSameSignature.of("a", "b")
}

/* GENERATED_FIR_TAGS: additiveExpression, classDeclaration, companionObject, functionDeclaration, objectDeclaration,
outProjection, primaryConstructor, propertyDeclaration, stringLiteral, vararg */
