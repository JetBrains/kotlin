// LL_FIR_DIVERGENCE
// JVM codegen not run which is what reports CONFLICTING_INHERITED_JVM_DECLARATIONS.
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: CODEGEN
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion(Any::class)
class Implicit {
}

@WithCompanion(Any::class)
class Explicit {
    companion object
}

@WithCompanion(Any::class)
class Named {
    companion object Static
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */
