// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE_FEATURE_TOGGLED: ImprovedTypeParameterCapturing
// The type parameters of the owner of a nested type alias aren't accessible in its expansion,
// so they mustn't shadow classifiers from outer scopes.

// FILE: lib.kt
package lib

class I

// FILE: main.kt
import lib.I

class T

class Owner<T, I> {
    typealias TopLevel = T
    typealias Imported = I
}

class Outer {
    class N

    class Owner2<N> {
        typealias FromOuter = N
    }
}

fun test(t: Owner.TopLevel, i: Owner.Imported, n: Outer.Owner2.FromOuter) {
    val t2: T = t
    val i2: I = i
    val n2: Outer.N = n
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, localProperty, nestedClass, nullableType,
propertyDeclaration, typeAliasDeclaration, typeParameter */
