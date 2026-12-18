// RUN_PIPELINE_TILL: FRONTEND
// FILE: harbor/Pilot.kt
package harbor

class Pilot

// FILE: main.kt
fun test(pilot: <!UNRESOLVED_REFERENCE, WHAT_TO_DO!>Pilot<!>) {
    val counter = <!UNRESOLVED_REFERENCE, WHAT_TO_DO!>AtomicInteger<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, localProperty, propertyDeclaration */
