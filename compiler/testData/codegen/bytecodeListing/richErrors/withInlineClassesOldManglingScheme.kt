// LANGUAGE: +RichErrors
// USE_OLD_INLINE_CLASSES_MANGLING_SCHEME

// The point of this test is to verify that union-type part of the mangled signature does
// not depend on the `-Xuse-14-inline-classes-mangling-scheme` flag.

inline value class IC(val value: Int) {
    fun none() {}
    fun inlineClass(x: IC) {}
    fun unionType(x: Int | RichError) {}
    fun both(x: Int | RichError, y: IC) {}
}

fun unionType(x: Int | RichError) {}
fun both(x: Int | RichError, y: IC) {}
fun bothNullable(x: Int? | RichError, y: IC?) {}
