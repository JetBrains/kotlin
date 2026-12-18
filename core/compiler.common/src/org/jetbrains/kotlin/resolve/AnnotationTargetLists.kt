/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("FunctionName")

package org.jetbrains.kotlin.resolve

import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget.*

object AnnotationTargetLists {
    val T_CLASSIFIER = targetList(CLASS)
    val T_TYPEALIAS = targetList(TYPEALIAS)

    val T_LOCAL_VARIABLE = targetList(LOCAL_VARIABLE) {
        onlyWithUseSiteTarget(PROPERTY_SETTER, VALUE_PARAMETER)
    }

    val T_CATCH_PARAMETER = targetList(LOCAL_VARIABLE, VALUE_PARAMETER)

    val T_DESTRUCTURING_DECLARATION = targetList(DESTRUCTURING_DECLARATION)

    val T_DESTRUCTURING_DECLARATION_NEW = targetList(DESTRUCTURING_DECLARATION) {
        extraTargets(LOCAL_VARIABLE)
    }

    private fun TargetListBuilder.propertyTargets(backingField: Boolean, delegate: Boolean) {
        if (backingField) extraTargets(FIELD)
        if (delegate) {
            onlyWithUseSiteTarget(VALUE_PARAMETER, PROPERTY_GETTER, PROPERTY_SETTER, FIELD)
        } else {
            onlyWithUseSiteTarget(VALUE_PARAMETER, PROPERTY_GETTER, PROPERTY_SETTER)
        }
    }

    /**
     * The first target, the one specific to [backingField] and [delegate], is the one rendered in diagnostics,
     * e.g., WRONG_MODIFIER_TARGET and WRONG_ANNOTATION_TARGET.
     */
    private fun propertyTargetList(
        backingField: Boolean,
        delegate: Boolean,
        withBackingField: KotlinTarget,
        withDelegate: KotlinTarget,
        withoutFieldOrDelegate: KotlinTarget,
        withAnyFieldOrDelegate: KotlinTarget,
    ): AnnotationTargetList =
        targetList(
            when {
                backingField -> withBackingField
                delegate -> withDelegate
                else -> withoutFieldOrDelegate
            }, withAnyFieldOrDelegate, PROPERTY
        ) {
            propertyTargets(backingField, delegate)
        }

    fun T_MEMBER_PROPERTY(backingField: Boolean, delegate: Boolean, isCompanionMember: Boolean): AnnotationTargetList =
        if (isCompanionMember) {
            propertyTargetList(
                backingField, delegate,
                withBackingField = COMPANION_MEMBER_PROPERTY_WITH_BACKING_FIELD,
                withDelegate = COMPANION_MEMBER_PROPERTY_WITH_DELEGATE,
                withoutFieldOrDelegate = COMPANION_MEMBER_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
                withAnyFieldOrDelegate = COMPANION_MEMBER_PROPERTY,
            )
        } else {
            propertyTargetList(
                backingField, delegate,
                withBackingField = MEMBER_PROPERTY_WITH_BACKING_FIELD,
                withDelegate = MEMBER_PROPERTY_WITH_DELEGATE,
                withoutFieldOrDelegate = MEMBER_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
                withAnyFieldOrDelegate = MEMBER_PROPERTY,
            )
        }

    @AnnotationTargetListForDeprecation
    val T_MEMBER_PROPERTY_IN_ANNOTATION = T_MEMBER_PROPERTY(backingField = false, delegate = false, isCompanionMember = false)

    fun T_TOP_LEVEL_PROPERTY(backingField: Boolean, delegate: Boolean, isCompanionExtension: Boolean): AnnotationTargetList =
        if (isCompanionExtension) {
            propertyTargetList(
                backingField, delegate,
                withBackingField = COMPANION_EXTENSION_PROPERTY_WITH_BACKING_FIELD,
                withDelegate = COMPANION_EXTENSION_PROPERTY_WITH_DELEGATE,
                withoutFieldOrDelegate = COMPANION_EXTENSION_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
                withAnyFieldOrDelegate = COMPANION_EXTENSION_PROPERTY,
            )
        } else {
            propertyTargetList(
                backingField, delegate,
                withBackingField = TOP_LEVEL_PROPERTY_WITH_BACKING_FIELD,
                withDelegate = TOP_LEVEL_PROPERTY_WITH_DELEGATE,
                withoutFieldOrDelegate = TOP_LEVEL_PROPERTY_WITHOUT_FIELD_OR_DELEGATE,
                withAnyFieldOrDelegate = TOP_LEVEL_PROPERTY,
            )
        }

    val T_PROPERTY_GETTER = targetList(PROPERTY_GETTER)
    val T_PROPERTY_SETTER = targetList(PROPERTY_SETTER)
    val T_BACKING_FIELD = targetList(BACKING_FIELD) {
        extraTargets(FIELD)
    }

    val T_VALUE_PARAMETER_WITHOUT_VAL = targetList(VALUE_PARAMETER)

    val T_VALUE_PARAMETER_WITH_VAL = targetList(VALUE_PARAMETER, PROPERTY, MEMBER_PROPERTY, PROPERTY_PARAMETER) {
        extraTargets(FIELD)
        onlyWithUseSiteTarget(PROPERTY_GETTER, PROPERTY_SETTER)
    }

    val T_FILE = targetList(FILE)

    val T_CONSTRUCTOR = targetList(CONSTRUCTOR)

    val T_LOCAL_FUNCTION = targetList(LOCAL_FUNCTION, FUNCTION) {
        onlyWithUseSiteTarget(VALUE_PARAMETER)
    }

    val T_MEMBER_FUNCTION = targetList(MEMBER_FUNCTION, FUNCTION) {
        onlyWithUseSiteTarget(VALUE_PARAMETER)
    }

    val T_COMPANION_MEMBER_FUNCTION = targetList(COMPANION_MEMBER_FUNCTION, FUNCTION) {
        onlyWithUseSiteTarget(VALUE_PARAMETER)
    }

    val T_TOP_LEVEL_FUNCTION = targetList(TOP_LEVEL_FUNCTION, FUNCTION) {
        onlyWithUseSiteTarget(VALUE_PARAMETER)
    }

    val T_COMPANION_EXTENSION_FUNCTION = targetList(COMPANION_EXTENSION_FUNCTION, FUNCTION) {
        onlyWithUseSiteTarget(VALUE_PARAMETER)
    }

    val T_EXPRESSION = targetList(EXPRESSION)

    val T_FUNCTION_LITERAL = targetList(LAMBDA_EXPRESSION, FUNCTION, EXPRESSION)

    val T_FUNCTION_EXPRESSION = targetList(ANONYMOUS_FUNCTION, FUNCTION, EXPRESSION)

    val T_OBJECT_LITERAL = targetList(OBJECT_LITERAL, CLASS, EXPRESSION)

    val T_TYPE_REFERENCE = targetList(TYPE) {
        onlyWithUseSiteTarget(VALUE_PARAMETER)
    }

    val T_TYPE_PARAMETER = targetList(TYPE_PARAMETER)

    val T_STAR_PROJECTION = targetList(STAR_PROJECTION)
    val T_TYPE_PROJECTION = targetList(TYPE_PROJECTION)

    val T_INITIALIZER = targetList(INITIALIZER)


    private fun targetList(vararg target: KotlinTarget, otherTargets: TargetListBuilder.() -> Unit = {}): AnnotationTargetList {
        val builder = TargetListBuilder(*target)
        builder.otherTargets()
        return builder.build()
    }

    val EMPTY = targetList()

    private class TargetListBuilder(vararg val defaultTargets: KotlinTarget) {
        private var canBeSubstituted: List<KotlinTarget> = listOf()
        private var onlyWithUseSiteTarget: List<KotlinTarget> = listOf()

        fun extraTargets(vararg targets: KotlinTarget) {
            canBeSubstituted = targets.toList()
        }

        fun onlyWithUseSiteTarget(vararg targets: KotlinTarget) {
            onlyWithUseSiteTarget = targets.toList()
        }

        fun build() = AnnotationTargetList(defaultTargets.toList(), canBeSubstituted, onlyWithUseSiteTarget)
    }
}

/**
 * This class represents possible target lists for a given annotation.
 *
 * Note: not intended for a structural comparison. Referential comparison can be used in exceptional cases,
 * see [AnnotationTargetLists.T_MEMBER_PROPERTY_IN_ANNOTATION] as an example.
 */
class AnnotationTargetList(
    val defaultTargets: List<KotlinTarget>,
    val canBeSubstituted: List<KotlinTarget> = emptyList(),
    val onlyWithUseSiteTarget: List<KotlinTarget> = emptyList()
) {
    @Suppress("POTENTIALLY_NON_REPORTED_ANNOTATION")
    @Deprecated(level = DeprecationLevel.ERROR, message = "These lists are not intended to compare them")
    override fun equals(other: Any?): Boolean {
        return super.equals(other)
    }

    override fun hashCode(): Int {
        return super.hashCode()
    }
}

object UseSiteTargetsList {
    val T_CONSTRUCTOR_PARAMETER = listOf(
        AnnotationUseSiteTarget.CONSTRUCTOR_PARAMETER,
        AnnotationUseSiteTarget.PROPERTY,
        AnnotationUseSiteTarget.FIELD
    )

    val T_PROPERTY = listOf(
        AnnotationUseSiteTarget.PROPERTY,
        AnnotationUseSiteTarget.FIELD
    )
}

@RequiresOptIn(message = "This target list is for deprecation reporting only and not intended to be widely used.")
annotation class AnnotationTargetListForDeprecation
