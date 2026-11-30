// LANGUAGE: +LateinitVals
// MODULE: top
// FILE: top.kt

open class Top {
    lateinit val value: String

    fun read(): String = value
}

// MODULE: middle(top)
// FILE: middle.kt

open class Middle : Top()

// MODULE: main(top, middle)
// FILE: main.kt

class Bottom : Middle()

fun box(): String {
    val bottom = Bottom()
    bottom.value = "OK"
    val top: Top = bottom
    return top.read()
}
