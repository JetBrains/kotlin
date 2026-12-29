// LANGUAGE: +LateinitVals
// MODULE: base
// FILE: base.kt

open class WithVal {
    open val value: String
        get() = "val"

    fun read(): String = value
}

// MODULE: middle(base)
// FILE: middle.kt

open class WithLateinitVal : WithVal() {
    override lateinit val value: String
}

open class WithLateinitVar : WithLateinitVal() {
    override lateinit var value: String
}

// MODULE: main(base, middle)
// FILE: main.kt

class WithVar : WithLateinitVar() {
    override var value: String = "var"
}

fun box(): String {
    if (WithVal().read() != "val") return "FAIL val"

    val lateinitVal = WithLateinitVal()
    lateinitVal.value = "lateinit val"
    if (lateinitVal.read() != "lateinit val") return "FAIL lateinit val: ${lateinitVal.read()}"

    val lateinitVar: WithLateinitVal = WithLateinitVar()
    lateinitVar.value = "first"
    (lateinitVar as WithLateinitVar).value = "lateinit var"
    if (lateinitVar.read() != "lateinit var") return "FAIL lateinit var: ${lateinitVar.read()}"

    val withVar: WithLateinitVal = WithVar()
    if (withVar.read() != "var") return "FAIL var initial: ${withVar.read()}"
    withVar.value = "through lateinit val"
    if (withVar.read() != "through lateinit val") return "FAIL var through lateinit val: ${withVar.read()}"
    (withVar as WithLateinitVar).value = "through lateinit var"
    if (withVar.read() != "through lateinit var") return "FAIL var through lateinit var: ${withVar.read()}"

    return "OK"
}
