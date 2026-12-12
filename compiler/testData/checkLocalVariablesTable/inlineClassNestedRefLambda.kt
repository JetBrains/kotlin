// WITH_STDLIB
// A lambda captures the `Ref` of a nested inline class. The `Ref` holds a box of the inner inline class, so it keeps the source name.

@JvmInline
value class PrimitiveUnderlying(val i: Int)

@JvmInline
value class Bounded<T : PrimitiveUnderlying>(val t: T)

fun call(f: () -> Unit) = f()

fun test(x: Bounded<PrimitiveUnderlying>) {
    var v = x
    call { v = x }
    println(v.t.i)
}

// METHOD : InlineClassNestedRefLambdaKt.test_cDGG0R4$lambda$0(Lkotlin/jvm/internal/Ref$ObjectRef;I)Lkotlin/Unit;
// VARIABLE : NAME=$$v$c$Bounded$$x TYPE=I
// VARIABLE : NAME=$v TYPE=Lkotlin/jvm/internal/Ref$ObjectRef;
