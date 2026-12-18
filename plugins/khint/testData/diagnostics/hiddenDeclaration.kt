// RUN_PIPELINE_TILL: FRONTEND
// FILE: harbor/Ship.kt
package harbor

class Ship

@Deprecated("Use 'Ship.dock' from 'harbor.ext' instead", level = DeprecationLevel.HIDDEN)
fun Ship.moor() {}

// FILE: main.kt
import harbor.Ship

fun test(ship: Ship) {
    ship.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>moor<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, stringLiteral */
