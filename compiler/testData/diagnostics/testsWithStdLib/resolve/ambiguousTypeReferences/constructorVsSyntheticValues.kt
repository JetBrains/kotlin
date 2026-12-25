// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-65789, KT-58920
// LANGUAGE: -PrioritizedEnumEntries -CompanionBlocks
// WITH_REFLECT

import kotlin.reflect.*

fun <T> take(arg: T): T = arg

enum class SomeClass {
    FIRST, LAST;

    class values {
        companion object
    }
    class <!REDECLARATION_DEPRECATION_WARNING!>entries<!> {
        companion object
    }
}

val resultValues = SomeClass.<!OVERLOAD_RESOLUTION_AMBIGUITY!>values<!>()
val resultValuesRef = SomeClass::<!OVERLOAD_RESOLUTION_AMBIGUITY!>values<!>

val resultEntries = take<SomeClass.entries.Companion>(<!DEPRECATED_ACCESS_TO_ENTRIES_AS_QUALIFIER!>SomeClass.entries<!>)
val resultEntriesRef = take<KFunction0<SomeClass.entries>>(SomeClass::entries)

/* GENERATED_FIR_TAGS: callableReference, classDeclaration, companionObject, enumDeclaration, enumEntry,
functionDeclaration, nestedClass, nullableType, objectDeclaration, propertyDeclaration, typeParameter */
