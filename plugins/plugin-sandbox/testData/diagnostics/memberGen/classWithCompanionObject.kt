// RUN_PIPELINE_TILL: FRONTEND
import org.jetbrains.kotlin.plugin.sandbox.CompanionWithFoo

@CompanionWithFoo
class Implicit

@CompanionWithFoo
class Explicit {
    // Explicit companion object will not have 'foo()' added.
    companion object
}

@CompanionWithFoo
class Named {
    // Explicit companion object will not have 'foo()' added.
    companion object Static
}

fun takeInt(x: Int) {}

fun test() {
    takeInt(Implicit.foo())
    takeInt(Implicit.Companion.foo())
    takeInt(Explicit.<!UNRESOLVED_REFERENCE!>foo<!>())
    takeInt(Explicit.Companion.<!UNRESOLVED_REFERENCE!>foo<!>())
    takeInt(Named.<!UNRESOLVED_REFERENCE!>foo<!>())
    takeInt(Named.Static.<!UNRESOLVED_REFERENCE!>foo<!>())
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration */
