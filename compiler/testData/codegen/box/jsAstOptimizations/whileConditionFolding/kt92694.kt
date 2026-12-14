// ISSUE: KT-92694
// CHECK_OPTIMIZED_JS
// EXPECT_GENERATED_JS: function=firstShortFor;firstShortDoWhile;firstShortForWithNestedIf;totalLengthOfNonNull expect=kt92694.optimized.js IGNORED_MODES=USE_CONST_AND_LET_FOR_VARIABLES
// EXPECT_GENERATED_JS: function=firstShortFor;firstShortDoWhile;firstShortForWithNestedIf;totalLengthOfNonNull expect=kt92694.optimized.constLet.js TARGET_MODES=USE_CONST_AND_LET_FOR_VARIABLES

// IGNORE_BACKEND: JS_IR, JS_IR_ES6

fun firstShortFor(xs: Array<String?>): String? {
    for (i in 0..<xs.size) {
        val x = xs[i]
        if (x == null) {
            break
        } else if (x.length == 1) {
            return x
        }
    }
    return null
}

fun firstShortDoWhile(xs: Array<String?>): String? {
    var i = 0
    do {
        val x = xs[i++]
        if (x == null) {
            break
        } else if (x.length == 1) {
            return x
        }
    } while (i < xs.size)
    return null
}


fun firstShortForWithNestedIf(xs: Array<String?>, stop: Boolean): String? {
    for (i in 0..<xs.size) {
        val x = xs[i]
        if (stop) {
            if (x == null) {
                break
            } else if (x.length == 1) {
                return x
            }
        }
    }
    return null
}

fun totalLengthOfNonNull(xs: Array<String?>, stop: Boolean): Int {
    var i = 0
    var n = 0
    while (i < xs.size) {
        if (xs[i] == null) {
            if (stop) break
        } else {
            n += xs[i]!!.length
        }
        i++
    }
    return n
}

fun box(): String {
    if (firstShortFor(arrayOf(null)) != null) return "fail 1"
    if (firstShortFor(arrayOf("ab", null, "c")) != null) return "fail 2"
    if (firstShortFor(arrayOf("ab", "c")) != "c") return "fail 3"

    if (firstShortDoWhile(arrayOf(null)) != null) return "fail 4"
    if (firstShortDoWhile(arrayOf("ab", null, "c")) != null) return "fail 5"
    if (firstShortDoWhile(arrayOf("ab", "c")) != "c") return "fail 6"

    if (firstShortForWithNestedIf(arrayOf(null), true) != null) return "fail 7"
    if (firstShortForWithNestedIf(arrayOf("ab", null, "c"), true) != null) return "fail 8"
    if (firstShortForWithNestedIf(arrayOf("ab", "c"), true) != "c") return "fail 9"
    if (firstShortForWithNestedIf(arrayOf(null), false) != null) return "fail 10"
    if (firstShortForWithNestedIf(arrayOf("ab", null, "c"), false) != null) return "fail 11"
    if (firstShortForWithNestedIf(arrayOf("ab", "c"), false) != null) return "fail 12"

    if (totalLengthOfNonNull(arrayOf(null), true) != 0) return "fail 13"
    if (totalLengthOfNonNull(arrayOf("ab", null, "c"), true) != 2) return "fail 14"
    if (totalLengthOfNonNull(arrayOf("ab", "c"), true) != 3) return "fail 15"
    if (totalLengthOfNonNull(arrayOf(null), false) != 0) return "fail 16"
    if (totalLengthOfNonNull(arrayOf("ab", null, "c"), false) != 3) return "fail 17"
    if (totalLengthOfNonNull(arrayOf("ab", "c"), false) != 3) return "fail 18"

    return "OK"
}
