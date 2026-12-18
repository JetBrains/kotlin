// Unsigned values are stored as their signed counterparts in the metadata, so the value type has to be taken into account
// FILE: Unsigned.kt
annotation class Unsigned(
    val ub: UByte,
    val us: UShort,
    val ui: UInt,
    val ul: ULong,
)

// FILE: WithSmallValues.kt
@Unsigned(1u, 2u, 3u, 4uL)
class WithSmallValues

// FILE: WithMaxValues.kt
// The maximal values are the trickiest ones as they are negative in their signed representation
@Unsigned(UByte.MAX_VALUE, UShort.MAX_VALUE, UInt.MAX_VALUE, ULong.MAX_VALUE)
class WithMaxValues

// FILE: Declarations.kt
// Declaration annotations are read from the metadata, where unsigned arguments are flagged; the bytecode keeps them signed
class Declarations @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) constructor(
    @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) val constructorProperty: Int,
) {
    @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    fun function(@Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) parameter: Int) {}

    fun @receiver:Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) Int.extension() {}

    context(@Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) contextParameter: String)
    fun withContextParameter() {}

    @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    val property: Int = 0

    @field:Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    val field: Int = 0

    @delegate:Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    val delegated: Int by lazy { 0 }

    var accessors: Int = 0
        @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) get
        @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL) set
}

// FILE: EnumEntries.kt
enum class EnumEntries {
    @Unsigned(255u, 65535u, 4294967295u, 18446744073709551615uL)
    ENTRY,
}
