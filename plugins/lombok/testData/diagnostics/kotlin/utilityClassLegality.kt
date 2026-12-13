// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91123
// FILE: UtilityClassLegality.kt

import lombok.experimental.UtilityClass

// Top-level, should be allowed
@UtilityClass
class TopLevelUtility {
    // Constructors are not allowed on a UtilityClass
    <!UTILITY_CLASS_CANNOT_HAVE_DECLARED_CONSTRUCTORS!>constructor()<!>
    <!UTILITY_CLASS_CANNOT_HAVE_DECLARED_CONSTRUCTORS!>constructor(value: String)<!>
}

// Interface, should not be allowed
<!ANNOTATION_HAS_NO_EFFECT, UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS!>@UtilityClass<!>
interface TopLevelInterface

// Enum, should not be allowed
<!ANNOTATION_HAS_NO_EFFECT, UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS!>@UtilityClass<!>
enum class TopLevelEnum

// Object, should not be allowed
<!ANNOTATION_HAS_NO_EFFECT, UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS!>@UtilityClass<!>
object TopLevelObject

class Outer {
    // Utility can be made static, should be allowed
    @UtilityClass
    class Utility

    inner class Inner {
        // Inner is non-static, should not be allowed
        <!UTILITY_CLASS_CANNOT_BE_MADE_STATIC!>@UtilityClass<!>
        <!NESTED_CLASS_NOT_ALLOWED!>class InvalidUtility<!>
    }

    // Inner class cannot be static, should have UTILITY_CLASS_ON_INNER_CLASS
    <!UTILITY_CLASS_ON_INNER_CLASS!>@UtilityClass<!>
    inner class InnerUtility

    // Open class cannot be final, should have UTILITY_CLASS_ON_OPEN_CLASS
    <!UTILITY_CLASS_ON_OPEN_CLASS!>@UtilityClass<!>
    open class OpenUtility
}

fun test() {
    // LocalUtility cannot be made static, should not be allowed
    <!ANNOTATION_HAS_NO_EFFECT, UTILITY_CLASS_ON_LOCAL_CLASS!>@UtilityClass<!>
    class LocalUtility

    // It cannot be instantiated, should have INVISIBLE_REFERENCE
    Outer.<!INVISIBLE_REFERENCE!>Utility<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, enumDeclaration, functionDeclaration, interfaceDeclaration, localClass,
nestedClass, objectDeclaration, secondaryConstructor */
