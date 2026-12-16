// RUN_PIPELINE_TILL: CODEGEN
// ISSUE: KT-90329
// LANGUAGE: +FullValueClasses
// WITH_STDLIB
// JDK_KIND: FULL_JDK_21

import java.util.IdentityHashMap
import java.util.WeakHashMap

inline value class Vc(val x: Int)

value class Full(val x: Int, val y: Int)

typealias ByIdentity<T> = IdentityHashMap<Any, T>

typealias VcKeys = IdentityHashMap<Vc, Int>

typealias WeakFullKeys<V> = WeakHashMap<Full, V>

typealias IdentityKeys<K> = IdentityHashMap<K, Int>

fun aliases() {
    ByIdentity<Full>()
    <!IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE!>VcKeys<!>()
    <!IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE!>WeakFullKeys<!><Int>()
    <!IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE!>IdentityKeys<!><Full>()
    val inferred: WeakHashMap<Full, Int> = <!IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE!>WeakHashMap<!>()
    val inferredAlias: IdentityKeys<Full> = <!IDENTITY_SENSITIVE_OPERATIONS_WITH_VALUE_TYPE!>IdentityKeys<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, javaFunction, localProperty, nullableType,
primaryConstructor, propertyDeclaration, typeAliasDeclaration, typeAliasDeclarationWithTypeParameter, typeParameter */
