/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.reflect.KClass

/**
 * Checks that [KtVisitorVoid] declares what a subclass needs to handle every element by overriding a single-argument method.
 *
 * For every `visitX(T, D)` method of [KtVisitor], [KtVisitorVoid] has to declare:
 *
 * - `visitX(T)`, the method to override;
 * - an override `visitX(T, Void)`, which passes the element to `visitX(T)`. It is final unless listed in [nonFinalOverrides].
 *
 * All three methods have to carry the same annotations, such as [KtExperimentalApi] and [Deprecated]. In addition, a non-final
 * override has to be deprecated.
 *
 * The test checks the declarations only: reflection shows neither which methods a method calls nor annotations without runtime
 * retention.
 */
class KtVisitorConsistencyTest {
    /** The `visitX(T, D)` methods of [KtVisitor] by [id]. */
    private val visitorMethods = KtVisitor::class.java.visitMethods(parameterCount = 2)

    /** The `visitX(T)` methods of [KtVisitorVoid] by [id]. */
    private val singleArgumentMethods = KtVisitorVoid::class.java.visitMethods(parameterCount = 1)

    /** The `visitX(T, Void)` methods of [KtVisitorVoid] by [id]. */
    private val overrides = KtVisitorVoid::class.java.visitMethods(parameterCount = 2)

    /**
     * The [id]s of the overrides that stay non-final: before KT-92363, [KtVisitorVoid] had no single-argument methods for these
     * elements, so subclasses had to override the two-argument ones. These overrides are deprecated instead.
     */
    private val nonFinalOverrides = setOf(
        "visitAnnotationUseSiteTarget(KtAnnotationUseSiteTarget)",
        "visitBackingField(KtBackingField)",
        "visitFileAnnotationList(KtFileAnnotationList)",
        "visitStringInterpolationPrefix(KtStringInterpolationPrefix)",
    )

    @Test
    fun testSingleArgumentMethods() {
        assertEquals(
            emptyList<String>(),
            (visitorMethods.keys - singleArgumentMethods.keys).sorted(),
            "`KtVisitor` methods without a single-argument method in `KtVisitorVoid`",
        )

        assertEquals(
            emptyList<String>(),
            (singleArgumentMethods.keys - visitorMethods.keys).sorted(),
            "Single-argument methods of `KtVisitorVoid` without a `KtVisitor` method",
        )
    }

    @Test
    fun testTwoArgumentOverrides() {
        assertEquals(
            emptyList<String>(),
            (singleArgumentMethods.keys - overrides.keys).sorted(),
            "Single-argument methods of `KtVisitorVoid` without a two-argument override",
        )

        assertEquals(
            emptyList<String>(),
            (overrides.keys - singleArgumentMethods.keys).sorted(),
            "Two-argument methods of `KtVisitorVoid` without a single-argument method",
        )
    }

    @Test
    fun testTwoArgumentOverridesAreFinal() {
        assertEquals(
            nonFinalOverrides,
            overrides.filterValues { !Modifier.isFinal(it.modifiers) }.keys,
            "Non-final two-argument overrides in `KtVisitorVoid`",
        )
    }

    @Test
    fun testAnnotations() {
        val methodsWithUnexpectedAnnotations = visitorMethods.filter { [id, visitorMethod] ->
            val annotations = visitorMethod.annotationClasses
            val overrideAnnotations = if (id in nonFinalOverrides) annotations + deprecationAnnotations else annotations

            singleArgumentMethods[id].hasOtherAnnotationsThan(annotations) || overrides[id].hasOtherAnnotationsThan(overrideAnnotations)
        }

        assertEquals(
            emptyList<String>(),
            methodsWithUnexpectedAnnotations.keys.sorted(),
            "`KtVisitor` methods whose `KtVisitorVoid` counterparts carry unexpected annotations",
        )
    }
}

/**
 * Returns the non-private `visit*` methods with [parameterCount] parameters that the class declares, by [id].
 * Synthetic bridges of generic overrides are skipped.
 */
private fun Class<*>.visitMethods(parameterCount: Int): Map<String, Method> = declaredMethods
    .filter { it.name.startsWith("visit") && !Modifier.isPrivate(it.modifiers) && !it.isSynthetic }
    .filter { it.parameterCount == parameterCount }
    .associateBy(Method::id)

/** The same for a single-argument method and its two-argument counterparts, for example, `visitImportAlias(KtImportAlias)`. */
private val Method.id: String
    get() = "$name(${parameterTypes.first().simpleName})"

private val Method.annotationClasses: Set<KClass<out Annotation>>
    get() = annotations.mapTo(mutableSetOf()) { it.annotationClass }

/** Whether the method carries other annotations than [expected]. A missing method (`null`) is reported by the other tests. */
private fun Method?.hasOtherAnnotationsThan(expected: Set<KClass<out Annotation>>): Boolean =
    this != null && this.annotationClasses != expected

/** The annotations of a deprecated Java method: the Java one and the Kotlin one, which adds the message and the level. */
private val deprecationAnnotations: Set<KClass<out Annotation>> = setOf(java.lang.Deprecated::class, Deprecated::class)
