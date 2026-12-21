// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92902
// LANGUAGE: +AnnotationAllUseSiteTarget
// FILE: JavaAnn.java
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

@Target({ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER})
public @interface JavaAnn {}

// FILE: MethodOnly.java
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
public @interface MethodOnly {}

// FILE: JavaFieldMethod.java
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.METHOD})
public @interface JavaFieldMethod {}

// FILE: JavaFieldParam.java
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.PARAMETER})
public @interface JavaFieldParam {}

// FILE: JavaFieldOnly.java
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

@Target(ElementType.FIELD)
public @interface JavaFieldOnly {}

// FILE: test.kt
@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY_GETTER)
annotation class FG

@Target(AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER)
annotation class FPar

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER)
annotation class FGS

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY)
annotation class FGP

@Target(AnnotationTarget.FIELD)
annotation class FieldOnlyK

@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class ParOnly

// The reproducer from the issue

annotation class A(<!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val x: String)
annotation class B(@all:MethodOnly val x: String)

class C {
    <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val computed: String get() = ""
    @all:MethodOnly val computed2: String get() = ""
}

// Annotation targets

class C10 { <!WRONG_ANNOTATION_TARGET!>@all:FG<!> val computed: String get() = "" }
annotation class A11(<!WRONG_ANNOTATION_TARGET!>@all:FG<!> val x: String)
annotation class A12(<!WRONG_ANNOTATION_TARGET!>@all:FPar<!> val x: String)
annotation class A15(<!WRONG_ANNOTATION_TARGET!>@all:JavaFieldMethod<!> val x: String)
annotation class A31(<!WRONG_ANNOTATION_TARGET!>@all:JavaFieldParam<!> val x: String)

// Setter parameter

class C7 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> var v: String get() = ""; set(value) {} }
class C13 { <!WRONG_ANNOTATION_TARGET!>@all:FPar<!> var v: String get() = ""; set(value) {} }
class C34 { <!WRONG_ANNOTATION_TARGET!>@all:FGS<!> var v: String get() = ""; set(value) {} }

// Declaration kind

<!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val topComputed: String get() = ""
<!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val String.ext: String get() = this
interface I5 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val x: String }
abstract class C6 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> abstract val x: String }
object O8 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val computed: String get() = "" }
class C27 { companion object { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val computed: String get() = "" } }
interface I9 { val x: String }
class C9 : I9 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> override val x: String get() = "" }
class C26 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> private val computed: String get() = "" }
class C32 { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val computed: String inline get() = "" }
class C33(@all:JavaAnn val x: String) { <!WRONG_ANNOTATION_TARGET!>@all:JavaAnn<!> val y: String get() = x }

// Field-only annotation

class C30 { <!WRONG_ANNOTATION_TARGET!>@all:FieldOnlyK<!> val computed: String get() = "" }
class C21 { <!WRONG_ANNOTATION_TARGET!>@all:JavaFieldOnly<!> val computed: String get() = "" }
annotation class A38(<!WRONG_ANNOTATION_TARGET!>@all:FieldOnlyK<!> val x: String)
annotation class A39(<!WRONG_ANNOTATION_TARGET!>@all:JavaFieldOnly<!> val x: String)

// The property has a field

class C16(@all:JavaAnn val x: String)
class C17 { @all:JavaAnn val x: String = "" }
class C18 {
    @all:JavaAnn val x: String = ""
        get() = field
}
class C19 { @all:JavaAnn lateinit var x: String }
object O28 { <!ANNOTATION_TARGETS_NON_EXISTENT_ACCESSOR!>@all:JavaAnn<!> const val K = "" }
@JvmInline value class V25(@all:JavaAnn val x: String)
class C40 { @all:FieldOnlyK val x: String = "" }

// PROPERTY among the targets

class C14 { @all:FGP val computed: String get() = "" }
annotation class A37(@all:FGP val x: String)

// No FIELD among the targets

annotation class B20(@all:MethodOnly val x: String)
class C20 { @all:MethodOnly val computed2: String get() = "" }
annotation class A23(@get:JavaAnn val x: String)

// Must keep reporting

class C22 { <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@all:ParOnly<!> val computed: String get() = "" }
annotation class A35(<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:FG<!> val x: String)
class C29 { @<!INAPPLICABLE_ALL_TARGET("delegated properties")!>all<!>:JavaAnn val d: String by lazy { "" } }
class C24 { <!WRONG_ANNOTATION_TARGET!>@JavaAnn<!> val computed: String get() = "" }

// Must keep compiling

annotation class A36(@JavaAnn val x: String)

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetAll, annotationUseSiteTargetField,
annotationUseSiteTargetPropertyGetter, classDeclaration, getter, interfaceDeclaration, javaType, lambdaLiteral,
objectDeclaration, primaryConstructor, propertyDeclaration, propertyDelegate, propertyWithExtensionReceiver, setter,
stringLiteral, thisExpression */
