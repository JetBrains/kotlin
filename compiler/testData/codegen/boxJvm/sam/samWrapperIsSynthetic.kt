// TARGET_BACKEND: JVM
// WITH_STDLIB
// SAM_CONVERSIONS: CLASS
// ISSUE: KT-92890

private fun samWrapper(job: () -> Unit): Runnable = Runnable(job)

@Suppress("NOTHING_TO_INLINE")
inline fun inlineSamWrapper(noinline job: () -> Unit): Runnable = Runnable(job)

fun box(): String {
    val wrapper = samWrapper {}.javaClass
    if (!wrapper.isSynthetic) return "Non-inline SAM wrapper is not synthetic: ${wrapper.name}"

    val inlineWrapper = inlineSamWrapper {}.javaClass
    if (!inlineWrapper.isSynthetic) return "Inline SAM wrapper is not synthetic: ${inlineWrapper.name}"

    return "OK"
}
