// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-89213

// FILE: DollarFields.java
import lombok.Builder;

@Builder
public class DollarFields {
    public int $amount;
    public String $name;
    public int plain;
}

// FILE: test.kt

fun test() {
    DollarFields.builder().`$amount`(5) // should be UNRESOLVED_REFERENCE
    DollarFields.builder().`$name`("") // should be UNRESOLVED_REFERENCE
    DollarFields.builder().plain(5)
}

/* GENERATED_FIR_TAGS: functionDeclaration, integerLiteral, javaFunction, stringLiteral */
