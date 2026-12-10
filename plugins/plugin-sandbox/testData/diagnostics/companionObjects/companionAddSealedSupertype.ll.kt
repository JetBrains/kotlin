// LL_FIR_DIVERGENCE
// KT-92570: NO_ELSE_IN_WHEN is not reported.
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

sealed interface Base {
    object Known : Base
}

@WithCompanion(Base::class)
class Implicit {
}

@WithCompanion(Base::class)
class Explicit {
    companion object
}

@WithCompanion(Base::class)
class Named {
    companion object Static
}

fun describe(base: Base): String = when (base) {
    Base.Known -> "Known"
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, equalityExpression, functionDeclaration,
interfaceDeclaration, nestedClass, objectDeclaration, sealed, stringLiteral, whenExpression, whenWithSubject */
