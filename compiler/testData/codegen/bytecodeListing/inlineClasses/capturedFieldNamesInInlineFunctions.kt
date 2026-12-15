// WITH_STDLIB
// A class in an inline function captures a value of an inline class in a field with the source name.
// An inliner of an older compiler regenerates such a class, and it does not know the encoded names.
// A class outside an inline function keeps the encoded name.
// A labeled receiver gets the field `$this_<label>`, and a recaptured value gets the field `$<name>$inlined`.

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

inline fun UInt.withDefault(f: () -> UInt = { this }): UInt = f()

inline fun inner(crossinline f: () -> UInt): () -> UInt = object : () -> UInt {
    override fun invoke(): UInt = f()
}

inline fun outer(u: UInt): () -> UInt = inner { u }

inline fun runInObject(crossinline f: () -> Int): () -> Int = object : () -> Int {
    override fun invoke(): Int = f()
}

// `caller` is not inline, so its objects keep the encoded names
fun caller(u: UInt): () -> Int = runInObject {
    object { fun get() = u.toInt() }.get()
}

// The receiver of a suspend lambda without a label keeps the captured field name of trunk
inline fun suspendReceiver(): suspend UInt.() -> (() -> Int) = {
    object : () -> Int {
        override fun invoke(): Int = toInt()
    }
}
