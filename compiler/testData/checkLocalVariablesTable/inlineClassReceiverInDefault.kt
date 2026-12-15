// WITH_STDLIB
// The static copy `$default` keeps the encoded inline class of the extension receiver.

open class C {
    open suspend fun UInt.foo(): Int = toInt()
    inline fun UInt.bar(x: Int = 1): Int = toInt() + x
}

// METHOD : C.bar-qim9Vi0$default(LC;IIILjava/lang/Object;)I
// VARIABLE : NAME=$i$f$bar-qim9Vi0 TYPE=I
// VARIABLE : NAME=$this TYPE=LC;
// VARIABLE : NAME=$v$c$kotlin$_UInt$$$receiver TYPE=I
// VARIABLE : NAME=x TYPE=I
