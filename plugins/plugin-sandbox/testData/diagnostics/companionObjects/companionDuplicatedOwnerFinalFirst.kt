// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// IGNORE_REVERSED_RESOLVE: Owner redeclaration results in different companion supertypes depending on FirSymbolProvider ordering.

// FILE: first.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

class First

<!FINAL_SUPERTYPE!>@WithCompanion(First::class)
class <!CLASSIFIER_REDECLARATION!>Owner<!><!>

// FILE: second.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Second

// Onwer redeclaration results in generated companion object recieving 'First' supertype
// due to FirSymbolProvider lookup of containing class.
<!FINAL_SUPERTYPE!>@WithCompanion(Second::class)
class <!CLASSIFIER_REDECLARATION!>Owner<!><!>

/* GENERATED_FIR_TAGS: classDeclaration, classReference, interfaceDeclaration */
