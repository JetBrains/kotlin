// MODULE: context
// FILE: context.kt
@JvmInline
value class IC(val x: Int)

class Foo {
    private var int: Int = 0
    private var ic: IC = IC(0)

    private fun call(i: Int, s: String, ic: IC): String = "$i $s ${ic.x}"
}

fun test(foo: Foo) {
    <caret_context>Unit
}

// MODULE: main
// MODULE_KIND: CodeFragment
// CONTEXT_MODULE: context
// FILE: fragment.kt
// CODE_FRAGMENT_KIND: BLOCK
foo.int = 1
foo.ic = IC(2)
foo.call(3, "s", IC(4))
