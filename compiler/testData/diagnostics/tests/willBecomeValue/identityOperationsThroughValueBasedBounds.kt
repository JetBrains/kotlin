// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-90323
// WITH_STDLIB
// JDK_KIND: FULL_JDK_21

import java.lang.ref.WeakReference
import java.time.ZoneId
import java.util.IdentityHashMap

fun <T : ZoneId> boundedByValueBasedClass(t: T, other: T) {
    synchronized(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>t<!>) {}
    <!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>t === other<!>
    WeakReference(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>t<!>)
    System.identityHashCode(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>t<!>)
    IdentityHashMap<<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>T<!>, Any>()
}

fun <T : ProcessHandle> boundedByValueBasedInterface(t: T) {
    synchronized(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>t<!>) {}
}

fun <T : ZoneId, U : T> boundedByTypeParameter(u: U) {
    synchronized(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>u<!>) {}
}

fun <T : ZoneId?> boundedByNullableValueBasedClass(t: T & Any) {
    synchronized(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>t<!>) {}
}

fun captured(zones: MutableList<out ZoneId>) {
    synchronized(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>zones[0]<!>) {}
    WeakReference(<!IDENTITY_SENSITIVE_OPERATION_ON_WILL_BECOME_VALUE_CLASS!>zones[0]<!>)
}

/* GENERATED_FIR_TAGS: capturedType, dnnType, equalityExpression, flexibleType, functionDeclaration, integerLiteral,
javaFunction, lambdaLiteral, nullableType, outProjection, typeConstraint, typeParameter */
