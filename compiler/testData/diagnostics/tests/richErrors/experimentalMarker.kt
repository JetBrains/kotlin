// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

// MODULE: lib
// LANGUAGE: -RichErrors
// FILE: decl.kt

@ExperimentalRichErrorApi
class MyExperimentalClass

@ExperimentalRichErrorApi
open class MyExperimentalBase {
    @ExperimentalRichErrorApi
    open fun foo() {}
}

// MODULE: featureEnabled(lib)
// LANGUAGE: +RichErrors
// FILE: featureEnabled.kt

fun useSiteWithFeature() {
    val p: MyExperimentalClass = MyExperimentalClass()
}

class InheritorWithFeature : MyExperimentalBase() {
    override fun foo() {}
}

// MODULE: featureDisabled(lib)
// LANGUAGE: -RichErrors
// FILE: featureDisabled.kt

fun useSiteWithoutFeature() {
    val p: <!OPT_IN_USAGE_ERROR!>MyExperimentalClass<!> = <!OPT_IN_USAGE_ERROR!>MyExperimentalClass<!>()
}

class InheritorWithoutFeature : <!OPT_IN_USAGE_ERROR!>MyExperimentalBase<!>() {
    override fun <!OPT_IN_OVERRIDE_ERROR!>foo<!>() {}
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, localProperty, override, propertyDeclaration */
