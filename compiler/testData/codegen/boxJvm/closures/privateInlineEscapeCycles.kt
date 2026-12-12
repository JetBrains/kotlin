// TARGET_BACKEND: JVM
// WITH_STDLIB
// FULL_JDK
// ISSUE: KT-92657

// FILE: lib.kt
package lib

import kotlin.jvm.JvmSerializableLambda

private inline fun closedFirst(value: String = closedSecond("OK")()): () -> String =
    @JvmSerializableLambda { value }

private inline fun closedSecond(value: String = closedFirst("OK")()): () -> String =
    @JvmSerializableLambda { value }

private inline fun escapingFirst(value: String = escapingSecond("OK")()): () -> String =
    @JvmSerializableLambda { value }

private inline fun escapingSecond(value: String = escapingFirst("OK")()): () -> String =
    @JvmSerializableLambda { value }

// This non-private inline caller makes the cycle escape.
internal inline fun escapingLambda(): () -> String = escapingFirst("OK")

// Non-inline observation helpers: obtain lambda classes without introducing escape roots.
internal fun closedFirstLambda(): () -> String = closedFirst("OK")
internal fun closedSecondLambda(): () -> String = closedSecond("OK")
internal fun secondLambdaFromEscapingCycle(): () -> String = escapingSecond("OK")

// FILE: box.kt
package app

import lib.*

private const val PUBLIC_ABI_FLAG = 1 shl 7

private fun isPublicAbi(javaClass: Class<*>): Boolean =
    javaClass.getAnnotation(Metadata::class.java).extraInt and PUBLIC_ABI_FLAG != 0

fun box(): String {
    for (lambda in listOf(closedFirstLambda(), closedSecondLambda())) {
        if (lambda() != "OK") return "closed cycle result"
        if (isPublicAbi(lambda.javaClass)) {
            return "closed cycle marked escaping"
        }
    }
    for (lambda in listOf(escapingLambda(), secondLambdaFromEscapingCycle())) {
        if (lambda() != "OK") return "escaping cycle result"
        if (!isPublicAbi(lambda.javaClass)) {
            return "escaping cycle not marked"
        }
    }
    return "OK"
}
