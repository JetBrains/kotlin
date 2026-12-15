// WITH_STDLIB
// A local function takes the underlying value of an inline class, so its parameter has the encoded name.

fun outerLocal(): Int {
    fun local(u: UInt): Int = u.toInt()
    return local(1u)
}

// METHOD : InlineClassLocalFunctionParameterKt.outerLocal$local(I)I
// VARIABLE : NAME=$v$c$kotlin$_UInt$$u TYPE=I
