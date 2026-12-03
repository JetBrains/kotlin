// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-89213

// FILE: DollarFields.kt
import lombok.Builder;

@Builder
class DollarFields {
    var `$amount`: Int = 0
    var `$name`: String = ""
    var plain: Int = 0
}

// FILE: DollarParameters.kt
import lombok.Builder;

@Builder
class DollarParameters(
    val `$amount`: Int,
    val `$name`: String,
    val plain: Int,
)

// FILE: test.kt

fun test() {
    DollarFields.builder().`$amount`(5) // should be UNRESOLVED_REFERENCE
    DollarFields.builder().`$name`("") // should be UNRESOLVED_REFERENCE
    DollarFields.builder().plain(5)
    DollarParameters.builder().`$amount`(5)
    DollarParameters.builder().`$name`("")
    DollarParameters.builder().plain(5)
}

/* GENERATED_FIR_TAGS: functionDeclaration, integerLiteral, javaFunction, stringLiteral */
