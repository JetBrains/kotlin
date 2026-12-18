// ISSUE: KT-91360
// LANGUAGE: +FullValueClasses

value object ValueObject

abstract value class AbstractValue

sealed value class SealedValue

value class FromAbstractValue(val x: Int) : AbstractValue()

value class FromSealedValue(val y: Int) : SealedValue()
