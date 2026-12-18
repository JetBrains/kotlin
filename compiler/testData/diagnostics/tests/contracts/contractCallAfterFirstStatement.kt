// RUN_PIPELINE_TILL: FRONTEND
// OPT_IN: kotlin.contracts.ExperimentalContracts

import kotlin.contracts.*

fun withContract(block: () -> Unit) {
    contract {
        <!LEAKED_IN_PLACE_LAMBDA, WRONG_INVOCATION_KIND!>callsInPlace(block, InvocationKind.EXACTLY_ONCE)<!>
    }
    block()
    <!CONTRACT_NOT_ALLOWED!>contract<!> {
        callsInPlace(<!LEAKED_IN_PLACE_LAMBDA!>block<!>, InvocationKind.EXACTLY_ONCE)
    }
}

fun withoutContract(block: () -> Unit) {
    block()
    <!CONTRACT_NOT_ALLOWED!>contract<!> {
        callsInPlace(block, InvocationKind.EXACTLY_ONCE)
    }
    block()
}

/* GENERATED_FIR_TAGS: contractCallsEffect, contracts, functionDeclaration, functionalType, lambdaLiteral */
