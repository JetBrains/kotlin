// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion(classId = "sandbox.Missing")
<!MISSING_DEPENDENCY_SUPERCLASS!>class Implicit<!> {
}

@WithCompanion(classId = "sandbox.Missing")
class Explicit {
    <!MISSING_DEPENDENCY_SUPERCLASS!>companion object<!>
}

@WithCompanion(classId = "sandbox.Missing")
class Named {
    companion <!MISSING_DEPENDENCY_SUPERCLASS!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */
