// RUN_PIPELINE_TILL: FRONTEND
// NO_RUNTIME

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion
<!MISSING_BUILT_IN_DECLARATION!>class Implicit<!> {
}

@WithCompanion
<!MISSING_BUILT_IN_DECLARATION!>class Explicit<!> {
    <!MISSING_BUILT_IN_DECLARATION!>companion object<!>
}

@WithCompanion
<!MISSING_BUILT_IN_DECLARATION!>class Named<!> {
    companion <!MISSING_BUILT_IN_DECLARATION!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */
