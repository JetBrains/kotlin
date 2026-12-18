// RUN_PIPELINE_TILL: FRONTEND
// FILE: harbor/Ship.kt
package harbor

class Ship(val name: String) {
    fun dock(berth: Int) {}
    fun leave() {}
}

// FILE: harbor/ext/Cargo.kt
package harbor.ext

import harbor.Ship

fun Ship.load(tons: Int) {}

// FILE: main.kt
import harbor.Ship

fun test(ship: Ship) {
    ship.<!UNRESOLVED_REFERENCE, WHAT_TO_DO!>moor<!>(3)
    ship.<!UNRESOLVED_REFERENCE!>unload<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, integerLiteral,
primaryConstructor, propertyDeclaration */
