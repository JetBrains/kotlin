// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91817
// WITH_STDLIB
// LANGUAGE_FEATURE_TOGGLED: ReportPropertyAnnotationsOnNonPropertyParameters

annotation class Anno(val s: String)

data class D(val x: Int, <!DATA_CLASS_NOT_PROPERTY_PARAMETER!><!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int<!>)
annotation class A(<!MISSING_VAL_ON_ANNOTATION_PARAMETER!><!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int<!>)
@JvmInline value class V(<!VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER!><!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int<!>)

class Secondary(<!PROPERTY_ANNOTATION_ON_NON_PROPERTY_PARAMETER_WARNING!>@field:Anno("")<!> a: Int) {
    constructor(<!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@field:Anno("")<!> b: String) : this(1)
}

class OtherTargets(
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@receiver:Anno("")<!> a: Int,
    <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@<!INAPPLICABLE_FILE_TARGET!>file<!>:Anno("")<!> b: Int,
    @<!INAPPLICABLE_ALL_TARGET!>all<!>:Anno("") c: Int,
    <!REDUNDANT_ANNOTATION_TARGET!>@param:Anno(<!UNRESOLVED_REFERENCE!>unresolved<!>)<!> d: Int,
    @Anno("") e: Int,
)

class Properties(
    @field:Anno("") val a: Int,
    @get:Anno("") val b: Int,
    @set:Anno("") var c: Int,
    @setparam:Anno("") var d: Int,
    @property:Anno("") val e: Int,
    <!INAPPLICABLE_TARGET_PROPERTY_HAS_NO_DELEGATE!>@delegate:Anno("")<!> val f: Int,
    @field:Anno(<!UNRESOLVED_REFERENCE!>unresolved<!>) val g: Int,
)

/* GENERATED_FIR_TAGS: annotationDeclaration, annotationUseSiteTargetAll, annotationUseSiteTargetField,
annotationUseSiteTargetFieldDelegate, annotationUseSiteTargetFile, annotationUseSiteTargetParam,
annotationUseSiteTargetProperty, annotationUseSiteTargetPropertyGetter, annotationUseSiteTargetPropertySetter,
annotationUseSiteTargetReceiver, annotationUseSiteTargetSetterParameter, classDeclaration, integerLiteral,
primaryConstructor, propertyDeclaration, secondaryConstructor, stringLiteral */
