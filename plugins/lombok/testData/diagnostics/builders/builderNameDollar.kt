// RUN_PIPELINE_TILL: FRONTEND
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
    DollarFields.builder().<!UNRESOLVED_REFERENCE!>`$amount`<!>(5)
    DollarFields.builder().<!UNRESOLVED_REFERENCE!>`$name`<!>("")
    DollarFields.builder().plain(5)
}

/* GENERATED_FIR_TAGS: functionDeclaration, integerLiteral, javaFunction, stringLiteral */
