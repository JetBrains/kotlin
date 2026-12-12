// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-91123
// FILE: UtilityClassAndFieldDefaultsExample.java

import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.experimental.UtilityClass;

@UtilityClass
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UtilityClassAndFieldDefaultsExample {
    int defaultField = 1;
}

// FILE: main.kt

fun foo() {
    // Becomes static, but not private: should be allowed
    UtilityClassAndFieldDefaultsExample.defaultField
}

/* GENERATED_FIR_TAGS: functionDeclaration, javaProperty */
