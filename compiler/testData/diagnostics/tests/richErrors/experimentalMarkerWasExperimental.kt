// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

// MODULE: lib
// API_VERSION: 2.6
// FILE: decl.kt

@file:Suppress(<!ERROR_SUPPRESSION!>"INVISIBLE_REFERENCE"<!>)

@SinceKotlin("2.6")
@WasExperimental(ExperimentalRichErrorApi::class)
fun newlyStableApi() {}

@SinceKotlin("2.6")
@WasExperimental(ExperimentalRichErrorApi::class)
class NewlyStableClass

// MODULE: featureEnabled(lib)
// LANGUAGE: +RichErrors
// API_VERSION: 2.5
// FILE: featureEnabled.kt

@file:Suppress(<!ERROR_SUPPRESSION!>"PRE_RELEASE_CLASS"<!>)

fun useSiteWithFeature() {
    newlyStableApi()
    val p: NewlyStableClass = NewlyStableClass()
}

// MODULE: explicitOptIn(lib)
// LANGUAGE: -RichErrors
// API_VERSION: 2.5
// OPT_IN: kotlin.ExperimentalRichErrorApi
// FILE: explicitOptIn.kt

@file:Suppress(<!ERROR_SUPPRESSION!>"PRE_RELEASE_CLASS"<!>)

fun useSiteWithExplicitOptIn() {
    newlyStableApi()
    val p: NewlyStableClass = NewlyStableClass()
}

// MODULE: noOptIn(lib)
// API_VERSION: 2.5
// LANGUAGE: -RichErrors
// FILE: noOptIn.kt

@file:Suppress(<!ERROR_SUPPRESSION!>"PRE_RELEASE_CLASS"<!>)

fun useSiteWithoutOptIn() {
    <!OPT_IN_USAGE_ERROR!>newlyStableApi<!>()
    val p: <!OPT_IN_USAGE_ERROR!>NewlyStableClass<!> = <!OPT_IN_USAGE_ERROR!>NewlyStableClass<!>()
}

/* GENERATED_FIR_TAGS: annotationUseSiteTargetFile, classDeclaration, classReference, functionDeclaration, localProperty,
propertyDeclaration, stringLiteral */
