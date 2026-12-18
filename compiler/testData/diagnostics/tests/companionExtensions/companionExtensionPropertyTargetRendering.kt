// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// RENDER_DIAGNOSTICS_FULL_TEXT
// ISSUE: KT-87416

import kotlin.reflect.KProperty

abstract class E

class Delegate {
    operator fun getValue(thisRef: Any?, property: KProperty<*>): Int = 1
}

@Target(AnnotationTarget.FUNCTION)
annotation class FunctionOnly

@Target(AnnotationTarget.FIELD)
annotation class FieldOnly

<!WRONG_MODIFIER_TARGET!>protected<!> companion fun E.f() {}

<!WRONG_MODIFIER_TARGET!>protected<!> companion val E.withoutField: Int get() = 1
<!WRONG_MODIFIER_TARGET!>protected<!> companion val E.withField = 1
<!WRONG_MODIFIER_TARGET!>protected<!> companion val E.withDelegate by Delegate()

<!WRONG_MODIFIER_TARGET!>open<!> companion val E.open: Int get() = 1
<!WRONG_MODIFIER_TARGET!>abstract<!> companion val E.abstract: Int

<!WRONG_ANNOTATION_TARGET!>@FunctionOnly<!>
companion val E.annotated: Int get() = 1

<!WRONG_ANNOTATION_TARGET!>@FieldOnly<!>
companion val E.fieldAnnotatedWithoutField: Int get() = 1
@FieldOnly
companion val E.fieldAnnotatedWithField = 1
<!WRONG_ANNOTATION_TARGET!>@FieldOnly<!>
companion val E.fieldAnnotatedWithDelegate by Delegate()

<!WRONG_MODIFIER_TARGET!>protected<!> val E.topLevelExtension: Int get() = 1

class C {
    companion {
        <!NON_FINAL_MEMBER_IN_FINAL_CLASS, WRONG_MODIFIER_TARGET!>open<!> val withoutField: Int get() = 1
        <!NON_FINAL_MEMBER_IN_FINAL_CLASS, WRONG_MODIFIER_TARGET!>open<!> val withField = 1
        <!NON_FINAL_MEMBER_IN_FINAL_CLASS, WRONG_MODIFIER_TARGET!>open<!> val withDelegate by Delegate()

        <!WRONG_ANNOTATION_TARGET!>@FunctionOnly<!>
        val functionAnnotated: Int get() = 1

        <!WRONG_ANNOTATION_TARGET!>@FieldOnly<!>
        val fieldAnnotatedWithoutField: Int get() = 1
        @FieldOnly
        val fieldAnnotatedWithField = 1
        <!WRONG_ANNOTATION_TARGET!>@FieldOnly<!>
        val fieldAnnotatedWithDelegate by Delegate()

        inline val inlineWithoutField: Int get() = 1
        <!WRONG_MODIFIER_TARGET!>inline<!> <!INLINE_PROPERTY_WITH_BACKING_FIELD!>val inlineWithField<!> = 1
    }
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classDeclaration, funWithExtensionReceiver, functionDeclaration, getter,
integerLiteral, nullableType, propertyDeclaration, propertyDelegate, propertyWithExtensionReceiver, starProjection */
