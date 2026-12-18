// ISSUE: KT-91908
// LANGUAGE: +AnnotationAllUseSiteTarget
import org.jetbrains.kotlin.plugin.sandbox.MetaSupertype

@MetaSupertype
@Target(AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.PROPERTY)
annotation class Saved<T>

@Target(AnnotationTarget.TYPE)
annotation class Tag(val n: Int)

class C(@all:Saved<@Tag(1) String> val x: String)

fun box(): String = C("OK").x
