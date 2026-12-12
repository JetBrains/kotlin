// WITH_STDLIB
// A lambda captures a `Ref` of a type parameter bounded by an inline class. The `Ref` holds a boxed value, so it keeps the source name.

fun call(f: () -> Unit) = f()

fun <T : UInt> f(x: T) {
    var v: T = x
    call { v = x }
    println(v)
}

// METHOD : InlineClassGenericRefLambdaKt.f_WZ4Q5Ns$lambda$0(Lkotlin/jvm/internal/Ref$ObjectRef;I)Lkotlin/Unit;
// VARIABLE : NAME=$$v$c$kotlin$_UInt$$x TYPE=I
// VARIABLE : NAME=$v TYPE=Lkotlin/jvm/internal/Ref$ObjectRef;
