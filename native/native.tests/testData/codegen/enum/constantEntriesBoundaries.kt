// Enums close to the constant object limits. Each of them must keep the source semantics.

// A mutable field: the entries cannot be constant objects.
enum class MutableField(var x: Int) { A(1), B(2) }

// A parameter that is not stored into a field with the same name.
enum class NotStored(x: Int) {
    A(1), B(2);

    val y = x * 2
}

// A constructor with an init block.
var initLog = ""
enum class WithInit(val x: Int) {
    A(1), B(2);

    init { initLog += "$x;" }
}

// A field that is not set from a constructor parameter.
enum class ExtraField(val x: Int) {
    A(1), B(2);

    val y = 10
}

// A nullable primitive field needs a boxed value.
enum class NullableInt(val x: Int?) { A(1), B(null) }

// The type of a constant differs from the type of its parameter.
enum class NullableString(val x: String?) { A("a"), B(null) }
enum class AnyField(val x: Any) { A(1), B("b") }

// A non-constant argument.
fun three() = 3
enum class NonConstArgument(val x: Int) { A(1), B(three()) }

// A default argument value.
enum class DefaultArgument(val x: Int = 7) { A, B(2) }

// A mix of constant entries and an entry with a body.
enum class Mixed(val x: Int) {
    A(1),
    B(2) { override fun f() = "b" },
    C(3);

    open fun f() = "x$x"
}

// A constructor parameter whose name clashes with the synthetic name parameter.
enum class ParameterNamedName(name: String) {
    A("first"), B("second");

    val label = name
}

fun box(): String {
    MutableField.A.x = 10
    if (MutableField.A.x != 10 || MutableField.B.x != 2) return "FAIL MutableField"
    if (NotStored.A.y != 2 || NotStored.B.y != 4) return "FAIL NotStored"
    if (WithInit.B.x != 2 || initLog != "1;2;") return "FAIL WithInit: $initLog"
    if (ExtraField.A.y != 10 || ExtraField.B.x != 2) return "FAIL ExtraField"
    if (NullableInt.A.x != 1 || NullableInt.B.x != null) return "FAIL NullableInt"
    if (NullableString.A.x != "a" || NullableString.B.x != null) return "FAIL NullableString"
    if (AnyField.A.x != 1 || AnyField.B.x != "b") return "FAIL AnyField"
    if (NonConstArgument.B.x != 3) return "FAIL NonConstArgument"
    if (DefaultArgument.A.x != 7 || DefaultArgument.B.x != 2) return "FAIL DefaultArgument"
    if (Mixed.entries.joinToString { it.f() } != "x1, b, x3") return "FAIL Mixed"
    if (ParameterNamedName.A.label != "first" || ParameterNamedName.A.name != "A") return "FAIL ParameterNamedName"
    return "OK"
}
