// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// FILE: first.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

class FinalFirst

<!FINAL_SUPERTYPE!>@WithCompanion(FinalFirst::class)
class <!CLASSIFIER_REDECLARATION!>Owner<!><!>

// FILE: second.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Second

@WithCompanion(Second::class)
cla<!FINAL_SUPERTYPE!>ss <!CLASSIFIER_REDECLARATION!>Owner<!>
