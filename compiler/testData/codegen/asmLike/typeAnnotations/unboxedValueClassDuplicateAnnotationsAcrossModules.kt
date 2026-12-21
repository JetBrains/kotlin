// ISSUE: KT-91070
// EMIT_JVM_TYPE_ANNOTATIONS
// RENDER_ANNOTATIONS
// WITH_STDLIB

// MODULE: lib
// FILE: lib.kt
package foo

@Target(AnnotationTarget.TYPE)
annotation class Anno(val value: String)

@Target(AnnotationTarget.TYPE)
annotation class B

@Target(AnnotationTarget.TYPE)
annotation class C

@Repeatable
@Target(AnnotationTarget.TYPE)
annotation class Repeated(val value: String)

@JvmInline
value class Z(val value: @Anno("underlying") @Repeated("underlying1") @Repeated("underlying2") @B String)

// MODULE: main(lib)
// FILE: main.kt
package bar

import foo.Anno
import foo.C
import foo.Repeated
import foo.Z

fun f(): @Anno("return") @Repeated("returned1") @Repeated("returned2") @C Z = Z("")
