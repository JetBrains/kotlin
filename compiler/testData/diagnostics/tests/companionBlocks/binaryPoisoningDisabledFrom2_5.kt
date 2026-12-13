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
    <!PRE_RELEASE_CLASS, PRE_RELEASE_CLASS!>C()<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, integerLiteral, propertyDeclaration */
