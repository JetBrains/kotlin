// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// FILE: first.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface First

@WithCompanion(First::class)
class <!CLASSIFIER_REDECLARATION!>Owner<!>

// FILE: second.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

class FinalSecond

@WithCompanion(FinalSecond::class)
class <!CLASSIFIER_REDECLARATION!>Owner<!>

/* GENERATED_FIR_TAGS: classDeclaration, classReference, interfaceDeclaration */
