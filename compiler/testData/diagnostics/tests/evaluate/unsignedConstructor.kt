// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
const val uByteZero = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!><!NO_VALUE_FOR_PARAMETER!>UByte<!>()<!>
const val uShortZero = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!><!NO_VALUE_FOR_PARAMETER!>UShort<!>()<!>
const val uIntZero = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!><!NO_VALUE_FOR_PARAMETER!>UInt<!>()<!>
const val uLongZero = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!><!NO_VALUE_FOR_PARAMETER!>ULong<!>()<!>

const val uByteOne = <!INVISIBLE_REFERENCE!>UByte<!>(1.toByte())
const val uShortOne = <!INVISIBLE_REFERENCE!>UShort<!>(1.toShort())
const val uIntOne = <!INVISIBLE_REFERENCE!>UInt<!>(1)
const val uLongOne = <!INVISIBLE_REFERENCE!>ULong<!>(1L)

const val uByteTwo = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>UByte(1.toByte(), <!TOO_MANY_ARGUMENTS!>2.toByte()<!>)<!>
const val uShortTwo = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>UShort(1.toShort(), <!TOO_MANY_ARGUMENTS!>2.toShort()<!>)<!>
const val uIntTwo = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>UInt(1, <!TOO_MANY_ARGUMENTS!>2<!>)<!>
const val uLongTwo = <!CONST_VAL_WITH_NON_CONST_INITIALIZER!>ULong(1L, <!TOO_MANY_ARGUMENTS!>2L<!>)<!>

/* GENERATED_FIR_TAGS: propertyDeclaration */
