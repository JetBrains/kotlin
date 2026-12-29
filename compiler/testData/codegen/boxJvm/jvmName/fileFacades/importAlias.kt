// TARGET_BACKEND: JVM
// WITH_STDLIB

// File facades with custom JVM name confuse AndroidTestGenerator.
// IGNORE_BACKEND: ANDROID

@file:Name("FacadeFromImportAlias")

import kotlin.jvm.JvmName as Name

fun foo(): String = "O"

fun box(): String {
    val facade = object {}.javaClass.enclosingClass ?: return "no enclosing class"
    if (facade.name != "FacadeFromImportAlias") return facade.name
    if (facade.declaredMethods.none { it.name == "foo" }) return "no foo in ${facade.name}"
    return "OK"
}
