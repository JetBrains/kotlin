// WITH_STDLIB
// The static copy `$suspendImpl` keeps the encoded inline class of the extension receiver.

open class C {
    open suspend fun UInt.foo(): Int = toInt()
    inline fun UInt.bar(x: Int = 1): Int = toInt() + x
}

// METHOD : C.foo-qim9Vi0$suspendImpl(LC;ILkotlin/coroutines/Continuation;)Ljava/lang/Object;
// VARIABLE : NAME=$completion TYPE=Lkotlin/coroutines/Continuation;
// VARIABLE : NAME=$this TYPE=LC;
// VARIABLE : NAME=$v$c$kotlin$_UInt$$$receiver TYPE=I
