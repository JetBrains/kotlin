// File facades with custom JVM name confuse AndroidTestGenerator.
// IGNORE_BACKEND: ANDROID

// FILE: annotations.kt
package demo

@Target(AnnotationTarget.FILE)
annotation class JvmName(val name: String)

@Target(AnnotationTarget.FILE)
annotation class JvmPackageName(val name: String)

@Target(AnnotationTarget.FILE)
annotation class JvmMultifileClass

// FILE: named.kt
@file:Label("Wrong")
package test

import demo.JvmName as Label

fun namedFacade(): String = object {}.javaClass.enclosingClass.name

// FILE: packaged.kt
@file:Label("wrong")
package test

import demo.JvmPackageName as Label

fun packagedFacade(): String = object {}.javaClass.enclosingClass.name

// FILE: multifile.kt
@file:JvmName("Renamed")
@file:Label
package test

import demo.JvmMultifileClass as Label

fun multifileFacade(): String = object {}.javaClass.enclosingClass.name

// FILE: box.kt
import test.*

fun box(): String {
    if (namedFacade() != "test.NamedKt") return namedFacade()
    if (packagedFacade() != "test.PackagedKt") return packagedFacade()
    if (multifileFacade() != "test.Renamed") return multifileFacade()
    return "OK"
}
