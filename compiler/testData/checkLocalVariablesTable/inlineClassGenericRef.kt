// WITH_STDLIB
// A `Ref` of a type parameter bounded by an inline class holds a boxed value, so it keeps the source name.

fun call(f: () -> Unit) = f()

fun <T : UInt> f(x: T) {
    var v: T = x
    call { v = x }
    println(v)
}

// METHOD : InlineClassGenericRefKt.f-WZ4Q5Ns(I)V
// VARIABLE : NAME=$v$c$kotlin$_UInt$$x TYPE=I
// VARIABLE : NAME=v TYPE=Lkotlin/jvm/internal/Ref$ObjectRef;
