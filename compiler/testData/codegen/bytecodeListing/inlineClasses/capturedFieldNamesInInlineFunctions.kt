// WITH_STDLIB
// A class in an inline function captures a value of an inline class in a field with the source name.
// An inliner of an older compiler regenerates such a class, and it does not know the encoded names.
// A class outside an inline function keeps the encoded name.

@JvmInline
value class V(val x: Int) {
    inline fun foo(f: () -> Int = { x }): Int = f()
}

inline fun bar(u: UInt, f: () -> UInt = { u }): UInt = f()

inline fun wrap(u: UInt): () -> UInt = object : () -> UInt {
    override fun invoke(): UInt = u
}

fun notInline(u: UInt): () -> UInt = object : () -> UInt {
    override fun invoke(): UInt = u
}
