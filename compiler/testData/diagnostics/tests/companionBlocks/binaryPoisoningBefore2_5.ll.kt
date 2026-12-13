// LL_FIR_DIVERGENCE
// No PRE_RELEASE_CLASS in AA tests
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// ALLOW_DANGEROUS_LANGUAGE_VERSION_TESTING
// LANGUAGE_VERSION: 2.4
// API_VERSION: 2.4
// LATEST_LV_DIFFERENCE
//    ^^^ Currently, LatestLV runner enables _other_ features like RichErrors which
//    ^^^ force prerelease binaries for dependent module.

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
