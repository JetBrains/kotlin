@file:OptIn(kotlin.native.runtime.NativeRuntimeApi::class, kotlin.experimental.ExperimentalNativeApi::class)

import kotlin.native.runtime.GC
import kotlin.native.ref.WeakReference

enum class Trivial { A, B }

enum class NonTrivial(val x: Int) { A(1), B(2) }

@NoInline
fun trivialEntriesRef() = WeakReference(Trivial.entries)

@NoInline
fun nonTrivialEntriesRef() = WeakReference(NonTrivial.entries)

fun box(): String {
    val trivial = trivialEntriesRef()
    val nonTrivial = nonTrivialEntriesRef()
    GC.collect()
    if (trivial.value == null) return "FAIL 1"
    if (nonTrivial.value == null) return "FAIL 2"
    if (trivial.value !== Trivial.entries) return "FAIL 3"
    if (nonTrivial.value !== NonTrivial.entries) return "FAIL 4"
    if (Trivial.valueOf("B") !== Trivial.B || NonTrivial.valueOf("B").x != 2) return "FAIL 5"
    return "OK"
}
