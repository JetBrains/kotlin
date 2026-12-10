// LL_FIR_DIVERGENCE
// Analysis API reports UNRESOLVED_REFERENCE instead of MISSING_BUILT_IN_DECLARATION
// due to differences in test infrastructure setup.
// LL_FIR_DIVERGENCE
// RUN_PIPELINE_TILL: FRONTEND
// NO_RUNTIME

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

@WithCompanion
<!UNRESOLVED_REFERENCE!>class Implicit<!> {
}

@WithCompanion
<!UNRESOLVED_REFERENCE!>class Explicit<!> {
    <!UNRESOLVED_REFERENCE!>companion object<!>
}

@WithCompanion
<!UNRESOLVED_REFERENCE!>class Named<!> {
    companion <!UNRESOLVED_REFERENCE!>object Static<!>
}

/* GENERATED_FIR_TAGS: classDeclaration, classReference, companionObject, objectDeclaration */
