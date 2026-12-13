// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// WITH_STDLIB

// FILE: declarations.kt
package test

import kotlin.reflect.KProperty

class StaticDelegate {
    operator fun getValue(thisRef: Nothing?, property: KProperty<*>): Int = 1
}

annotation class Members(val x: Int) {
    companion {
        const val CONST = 42
        const val CONST_STRING = "const"
        const val CONST_EXPRESSION = CONST + 1
        const val CONST_FROM_OTHER = Outer.Inner.V * 2

        <!ANNOTATION_CLASS_MEMBER!>fun function(): Int<!> = 1
        inline <!ANNOTATION_CLASS_MEMBER!>fun inlineFunction(block: () -> Int): Int<!> = block()
        context(s: String)
        <!ANNOTATION_CLASS_MEMBER!>fun contextual(): Int<!> = s.length
        <!ANNOTATION_CLASS_MEMBER, COMPANION_BLOCK_MEMBER_EXTENSION!>fun String.extension()<!> {}

        <!ANNOTATION_CLASS_MEMBER!>val notConst<!> = 42
        <!ANNOTATION_CLASS_MEMBER!>var mutable<!> = 1
        <!ANNOTATION_CLASS_MEMBER!>val getterOnly: Int<!>
            get() = 1
        lateinit <!ANNOTATION_CLASS_MEMBER!>var late: String<!>
        <!ANNOTATION_CLASS_MEMBER!>val delegated: Int<!> by StaticDelegate()
        <!ANNOTATION_CLASS_MEMBER!>val lazyProp<!> by lazy { 1 }
        <!INAPPLICABLE_JVM_FIELD!>@JvmField<!>
        <!ANNOTATION_CLASS_MEMBER!>val jvmField<!> = 1
    }
}

annotation class Visibilities {
    companion {
        public const val PUBLIC_CONST = 1
        <!WRONG_MODIFIER_CONTAINING_DECLARATION!>internal<!> const val INTERNAL_CONST = 1
        <!WRONG_MODIFIER_CONTAINING_DECLARATION!>protected<!> const val PROTECTED_CONST = 1
        <!WRONG_MODIFIER_CONTAINING_DECLARATION!>private<!> const val PRIVATE_CONST = 1
    }
}

annotation class WithDefaults(
    val a: Int = DEFAULT_A,
    val b: String = WithDefaults.DEFAULT_B,
    val c: Int = <!ANNOTATION_PARAMETER_DEFAULT_VALUE_MUST_BE_CONSTANT!>NOT_CONST_C<!>,
) {
    companion {
        const val DEFAULT_A = 1
        const val DEFAULT_B = "b"
        <!ANNOTATION_CLASS_MEMBER!>val NOT_CONST_C<!> = 3
    }
}

annotation class Outer {
    annotation class Inner(val v: Int) {
        companion {
            const val V = 7
        }
    }
}

annotation class ConstInBoth {
    companion {
        const val X = 1
    }
    companion object {
        const val Y = X + 1
    }
}

annotation class ConstInBlockJvmFieldInObject {
    companion {
        const val X = 1
    }
    companion object {
        <!INAPPLICABLE_JVM_FIELD!>@JvmField<!>
        val Y = 1
    }
}

@Target(AnnotationTarget.FIELD)
annotation class BackingFieldOnly

@Target(AnnotationTarget.PROPERTY)
annotation class PropertyOnly

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY)
annotation class PropertyAndBackingField

@Target(AnnotationTarget.FUNCTION)
annotation class FunctionOnly

annotation class AnnotatedConsts {
    companion {
        @BackingFieldOnly
        @Members(Members.CONST)
        const val ANNOTATED = 1

        @PropertyOnly
        const val PROPERTY_TARGET = 1

        @BackingFieldOnly
        @PropertyOnly
        @PropertyAndBackingField
        const val ALL_TARGETS = 1

        @property:PropertyAndBackingField
        @field:PropertyAndBackingField
        const val EXPLICIT_USE_SITES = 1

        <!WRONG_ANNOTATION_TARGET_WITH_USE_SITE_TARGET!>@get:PropertyOnly<!>
        const val GETTER_USE_SITE = 1

        @Members(ANNOTATED)
        @SelfAnnotated(SelfAnnotated.SELF)
        const val ANNOTATED_WITH_SIBLING = 2

        <!WRONG_ANNOTATION_TARGET!>@FunctionOnly<!>
        const val WRONG_TARGET = 3
    }
}

annotation class SelfAnnotated(val v: Int) {
    companion {
        @SelfAnnotated(SELF)
        const val SELF = 1
    }
}

// FILE: usages.kt
package test

import kotlin.reflect.*

@Members(Members.CONST)
fun constArgument() {}

@Members(Members.CONST + Outer.Inner.V + Members.CONST_FROM_OTHER)
fun constExpressionArgument() {}

@Members(<!NON_CONST_VAL_USED_IN_CONSTANT_EXPRESSION!>Members.notConst<!>)
fun nonConstArgument() {}

@Members(<!ANNOTATION_ARGUMENT_MUST_BE_CONST!>Members.function()<!>)
fun callArgument() {}

@WithDefaults
fun defaults() {}

@WithDefaults(b = WithDefaults.DEFAULT_B + Members.CONST_STRING, c = WithDefaults.DEFAULT_A)
fun explicitArguments() {}

fun usages() {
    val sum: Int = Members.CONST + Members.CONST_EXPRESSION + ConstInBoth.X + ConstInBoth.Y
    val string: String = Members.CONST_STRING + WithDefaults.DEFAULT_B
    Visibilities.PUBLIC_CONST
    Visibilities.<!INVISIBLE_REFERENCE!>PRIVATE_CONST<!>

    val constRef: KProperty0<Int> = Members::CONST
    val stringRef: KProperty0<String> = Members::CONST_STRING
    val nestedRef: KProperty0<Int> = Outer.Inner::V
    val boundToInstance = Members(1)::<!UNRESOLVED_REFERENCE!>CONST<!>
}

/* GENERATED_FIR_TAGS: additiveExpression, annotationDeclaration, callableReference, classDeclaration,
funWithExtensionReceiver, functionDeclaration, functionDeclarationWithContext, functionalType, getter, integerLiteral,
lambdaLiteral, localProperty, multiplicativeExpression, nestedClass, nullableType, objectDeclaration, primaryConstructor,
propertyDeclaration, propertyDelegate, starProjection, stringLiteral */
