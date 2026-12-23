// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-92882
import org.jetbrains.kotlin.plugin.sandbox.AllOpen

@AllOpen
annotation class Open

fun test() {
    @AllOpen
    fun annotated() {}

    @Open
    fun metaAnnotated() {}

    fun notAnnotated() {}
}

/* GENERATED_FIR_TAGS: annotationDeclaration, functionDeclaration, localFunction */
