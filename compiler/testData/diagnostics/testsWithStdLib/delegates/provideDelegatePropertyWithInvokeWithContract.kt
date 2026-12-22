// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-93005
// OPT_IN: kotlin.contracts.ExperimentalContracts, kotlin.contracts.ExperimentalExtendedContracts

import kotlin.contracts.*

class Delegate
operator fun Delegate?.getValue(x: Any?, y: Any?): String = ""

class Invokable
operator fun Invokable.invoke(x: Any?, y: Any?): Delegate? {
    contract { (y != null) implies returnsNotNull() }
    return if (y != null) Delegate() else null
}

class Provider {
    val provideDelegate = Invokable()
    operator fun getValue(x: Any?, y: Any?): Int = 0
}

fun test() {
    val a by <!NOT_FUNCTION_AS_OPERATOR!>Provider()<!>
    a.length
}

/* GENERATED_FIR_TAGS: classDeclaration, contractImpliesReturnEffect, contracts, equalityExpression,
funWithExtensionReceiver, functionDeclaration, ifExpression, integerLiteral, lambdaLiteral, localProperty, nullableType,
propertyDeclaration, propertyDelegate, stringLiteral */
