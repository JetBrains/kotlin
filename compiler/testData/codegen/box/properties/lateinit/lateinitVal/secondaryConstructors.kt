// LANGUAGE: +LateinitVals

open class Base(val tag: String)

class Derived : Base {
    lateinit val value: String

    constructor() : super("default")

    constructor(tag: String) : super(tag)

    constructor(number: Int) : this(number.toString())
}

fun check(derived: Derived, expectedTag: String): String? {
    if (derived.tag != expectedTag) return "FAIL tag: ${derived.tag}"
    derived.value = expectedTag
    if (derived.value != expectedTag) return "FAIL value: ${derived.value}"
    return null
}

fun box(): String {
    check(Derived(), "default")?.let { return it }
    check(Derived("custom"), "custom")?.let { return it }
    check(Derived(42), "42")?.let { return it }
    return "OK"
}
