// WITH_STDLIB
// The `Ref` of a nested inline class holds a box of the inner inline class, so it keeps the source name.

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

// METHOD : InlineClassNestedRefKt.test-cDGG0R4(I)V
// VARIABLE : NAME=$v$c$Bounded$$x TYPE=I
// VARIABLE : NAME=v TYPE=Lkotlin/jvm/internal/Ref$ObjectRef;
