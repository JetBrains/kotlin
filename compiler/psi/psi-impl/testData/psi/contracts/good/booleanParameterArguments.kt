// INCONSISTENT_STUB_ROUND_TRIP: KT-91918
@file:OptIn(ExperimentalContracts::class)

import kotlin.contracts.*

fun Boolean.returnsBooleanReceiver(): Boolean {
    contract {
        returnsParameter(this@returnsBooleanReceiver)
    }
    return this
}

fun returnsBooleanParameter(b: Boolean): Boolean {
    contract {
        returnsParameter(b)
    }
    return b
}

fun booleanIsNotNull(b: Boolean) {
    contract {
        returns() implies (b != null)
    }
}

fun booleanIsInstance(b: Boolean) {
    contract {
        returns() implies (b is Boolean)
    }
}
