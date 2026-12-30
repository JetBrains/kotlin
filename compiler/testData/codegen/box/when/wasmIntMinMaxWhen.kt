// TARGET_BACKEND: WASM

private fun extremeValue(value: Int): String = when (value) {
    Int.MIN_VALUE -> "min"
    0 -> "zero"
    Int.MAX_VALUE -> "max"
    else -> "other"
}

private fun sparseValue(value: Int): Int = when (value) {
    -1000000 -> 1
    -700000 -> 2
    -400000 -> 3
    -100000 -> 4
    100000 -> 5
    400000 -> 6
    700000 -> 7
    1000000 -> 8
    else -> 0
}

private fun oneElement(value: Int): Int = when (value) {
    42 -> 1
    else -> 0
}

private fun twoElements(value: Int): Int = when (value) {
    -1 -> 1
    1 -> 2
    else -> 0
}

fun box(): String {
    if (extremeValue(Int.MIN_VALUE) != "min") return "min"
    if (extremeValue(0) != "zero") return "zero"
    if (extremeValue(Int.MAX_VALUE) != "max") return "max"
    if (extremeValue(1) != "other") return "extreme else"

    val sparseInputs = listOf(
        -1100000, -1000000, -900000, -700000, -600000, -400000, -300000, -100000, 0,
        100000, 200000, 400000, 500000, 700000, 800000, 1000000, 1100000,
    )
    val sparseExpected = listOf(0, 1, 0, 2, 0, 3, 0, 4, 0, 5, 0, 6, 0, 7, 0, 8, 0)
    if (sparseInputs.map(::sparseValue) != sparseExpected) return "sparse"

    if (oneElement(42) != 1 || oneElement(0) != 0) return "one element"
    if (twoElements(-1) != 1 || twoElements(1) != 2 || twoElements(0) != 0) return "two elements"
    return "OK"
}
