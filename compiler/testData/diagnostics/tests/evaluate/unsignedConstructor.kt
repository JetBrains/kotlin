// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
const val uByteZero = UByte()
const val uShortZero = UShort()
const val uIntZero = UInt()
const val uLongZero = ULong()

const val uByteOne = UByte(1.toByte())
const val uShortOne = UShort(1.toShort())
const val uIntOne = UInt(1)
const val uLongOne = ULong(1L)

const val uByteTwo = UByte(1.toByte(), 2.toByte())
const val uShortTwo = UShort(1.toShort(), 2.toShort())
const val uIntTwo = UInt(1, 2)
const val uLongTwo = ULong(1L, 2L)

/* GENERATED_FIR_TAGS: propertyDeclaration */
