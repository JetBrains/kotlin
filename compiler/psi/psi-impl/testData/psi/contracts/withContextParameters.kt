// LANGUAGE: +ContextParameters
// INCONSISTENT_STUB_ROUND_TRIP: KT-91918
@file:OptIn(ExperimentalContracts::class)
import kotlin.contracts.*

context(a: Boolean?)
fun conditionInContext() {
    contract { returns() implies (a != null) }
}
