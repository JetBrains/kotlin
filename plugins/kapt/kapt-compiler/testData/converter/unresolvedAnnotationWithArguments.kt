// CORRECT_ERROR_TYPES

// FILE: lib/Constants.java
package lib;

public class Constants {
    public static final int INT = 7;
}

// FILE: test.kt
@file:Suppress("UNRESOLVED_REFERENCE")
package test

import gen.Anno
import gen.AliasedOriginal as Aliased
import lib.Constants

const val CONST = "const"

enum class E { X }

annotation class Known(val s: String, vararg val ints: Int)

class C {
    @Anno("x")
    fun positional() {}

    @Anno("x", "y")
    fun vararg() {}

    @Anno("x", *["y", "z"])
    fun spread() {}

    @Anno(*arrayOf("x"))
    fun singleSpread() {}

    @Anno("x", *arrayOf("y", *arrayOf("z")))
    fun nestedSpread() {}

    @Anno("x", name = "y")
    fun positionalAndNamed() {}

    @Anno(i = 1, neg = -1, l = 5000000000, f = 1.5f, d = 2.5, c = 'c', b = true, s = CONST + "!", java = Constants.INT)
    fun constants() {}

    @Anno(array = ["x", "y"], arrayOf = arrayOf("x"), ints = intArrayOf(1, 2), empty = [])
    fun arrays() {}

    @Anno(known = String::class, unknown = gen.Missing::class, aliased = Aliased::class, all = [Int::class, gen.Missing::class])
    fun classes() {}

    @Anno(known = E.X, unknown = gen.GenEnum.A, all = [E.X])
    fun enums() {}

    @Anno(known = Known("x", 1, 2), unknown = gen.Nested("x", i = 1), all = [Known("x"), Known("y")])
    fun nested() {}

    @Anno
    fun none() {}
}

@Anno("x")
fun topLevel(@Anno("y") p: Int) {}
