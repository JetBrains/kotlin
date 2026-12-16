@file:OptIn(ExperimentalContracts::class, ExperimentalExtendedContracts::class)

import kotlin.contracts.*

fun isNotNull(b: Boolean) {
    contract {
        returns() implies (b != null)
    }
}

fun isNull(b: Boolean) {
    contract {
        returns() implies (b == null)
    }
}

fun isInstance(b: Boolean) {
    contract {
        returns() implies (b is Comparable<*>)
    }
}

fun returnsParameter(b: Boolean): Boolean {
    contract {
        returnsParameter(b)
    }
    return b
}

fun Boolean.receiverIsNotNull() {
    contract {
        returns() implies (this@receiverIsNotNull != null)
    }
}

fun Boolean.returnsReceiver(): Boolean {
    contract {
        returnsParameter(this@returnsReceiver)
    }
    return this
}

context(c: Boolean)
fun contextParameterIsInstance() {
    contract {
        returns() implies (c is Comparable<*>)
    }
}

// Red code below: `callsInPlace`, `holdsIn` and `returnsResultOf` take a `Function`
fun callsInPlaceOnBoolean(b: Boolean) {
    contract {
        callsInPlace(b)
    }
}

fun holdsInOnBoolean(b: Boolean, c: Boolean) {
    contract {
        c holdsIn b
    }
}

fun returnsResultOfBoolean(b: Boolean): Boolean {
    contract {
        returnsResultOf(b)
    }
    return b
}
