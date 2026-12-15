// WITH_STDLIB
// The boxed bridge of `@JvmExposeBoxed` gets a boxed value, so the receiver keeps the plain name.

@JvmInline value class V(val x: Int)

@OptIn(ExperimentalStdlibApi::class)
@JvmExposeBoxed
fun V.exposed(): Int = x

// METHOD : InlineClassExposedBoxedReceiverKt.exposed(LV;)I
// VARIABLE : NAME=$this$exposed TYPE=LV;
