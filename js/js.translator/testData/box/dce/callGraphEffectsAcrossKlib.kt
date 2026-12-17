// ONLY_IR_DCE
// ENABLE_UNUSED_PROPERTY_DCE

// MODULE: lib
// FILE: library.kt
package library

external fun record(tag: String): Int

fun writeLeaf(): Int = record("L")

fun writeMid(): Int = writeLeaf()

class Target(var n: Int)

inline fun mutateInner(target: Target): Int {
    target.n = 11
    return 0
}

inline fun mutateOuter(target: Target): Int = mutateInner(target)

// MODULE: klib_effects(lib)
// FILE: main.kt
import library.*

external var trace: String

fun writeEntry(): Int = writeMid()

fun inlineMutation(target: Target): Int = mutateOuter(target)

class WriteHolder {
    val unused = writeEntry()
}

class MutationHolder(target: Target) {
    val unused = inlineMutation(target)
}

fun box(): String {
    trace = ""
    WriteHolder()
    if (trace != "L") return "Library non-inline writer: $trace"

    val target = Target(0)
    MutationHolder(target)
    if (target.n != 11) return "Serialized inline mutation: ${target.n}"
    return "OK"
}

// FILE: host.js
var trace = "";

function record(tag) {
    trace += tag;
    return 0;
}
