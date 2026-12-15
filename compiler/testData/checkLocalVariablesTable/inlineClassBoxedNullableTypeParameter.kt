// WITH_STDLIB
// A nullable type parameter bounded by an inline class over a nullable type is boxed, so its slot keeps the source name.

@JvmInline
value class NullableRef(val s: String?)

fun <T : NullableRef> f(nullable: T?): String? = nullable?.s

// METHOD : InlineClassBoxedNullableTypeParameterKt.f-N2dZ7eE(LNullableRef;)Ljava/lang/String;
// VARIABLE : NAME=nullable TYPE=LNullableRef;
