// LL_FIR_DIVERGENCE
// No PRE_RELEASE_CLASS in AA tests
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// LATEST_LV_DIFFERENCE

// MODULE: m1
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// FILE: m1.kt
class C {
    companion {
        fun foo() {}
    }
}

// MODULE: m2(m1)
// LANGUAGE: -CompanionBlocks -CompanionExtensions
// FILE: m2.kt
fun test() {
    C()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, propertyDeclaration */
