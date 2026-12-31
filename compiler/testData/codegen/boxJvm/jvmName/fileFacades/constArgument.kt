// TARGET_BACKEND: JVM
// WITH_STDLIB
// LANGUAGE: -ForbidNonLiteralStringArgumentsForCompilerRequiredAnnotationParameters

// File facades with custom JVM name confuse AndroidTestGenerator.
// IGNORE_BACKEND: ANDROID

@file:JvmName(NAME)

private const val NAME = "FacadeFromConst"

fun foo(): String = "O"

fun box(): String {
    val facade = object {}.javaClass.enclosingClass ?: return "no enclosing class"
    if (facade.name != "FacadeFromConst") return facade.name
    if (facade.declaredMethods.none { it.name == "foo" }) return "no foo in ${facade.name}"
    return "OK"
}
