// COMPILER_ARGUMENTS: -XXLanguage:-AnnotationsInMetadata
// Without annotations in the metadata, declaration annotations are read from the bytecode, where unsigned arguments are signed
// FILE: Unsigned.kt
annotation class Unsigned(
    val ub: UByte,
    val us: UShort,
    val ui: UInt,
    val ul: ULong,
)

// FILE: Declarations.kt
@Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
class Declarations {
    @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    fun function(@Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) parameter: Int) {}

    @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    val property: Int = 0
}
