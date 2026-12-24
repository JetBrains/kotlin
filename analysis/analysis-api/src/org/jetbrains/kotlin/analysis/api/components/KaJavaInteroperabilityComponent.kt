/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiMember
import com.intellij.psi.PsiType
import org.jetbrains.kotlin.analysis.api.KaContextParameterApi
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedClassSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaTypeMappingMode

/**
 * The session component for Java interoperability:
 * it maps Kotlin types and symbols to their Java PSI and JVM counterparts, such as [asPsiType].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaJavaInteroperabilityComponent : KaLifetimeOwner {
    /**
     * Converts the given [KaType] to a [PsiType] in the context of the [useSitePosition].
     *
     * [PsiType] is JVM conception, so this method will return `null` for non-JVM platforms, unless [allowNonJvmPlatforms] is set.
     *
     * @receiver The [KaType] to convert.
     *
     * @param useSitePosition Determines whether the given [KaType] needs to be approximated.
     * For instance, if the given type is local but the use site is in the same local scope, we do not need to approximate the local type.
     * However, when exposed to the public as a return type, the resulting type must be approximated accordingly.
     *
     * @param allowErrorTypes Determines whether the [KaType] should still be converted if it contains an error type. When this option is
     * `false`, the result will be `null` if the [KaType] contains an error type. When `true`, erroneous types will be replaced with the
     * `error.NonExistentClass` type.
     *
     * @param suppressWildcards Indicates whether wildcards in type arguments should be suppressed. This option works similar to adding a
     * [JvmSuppressWildcards] annotation to the containing declaration.
     *
     * - `true` means they should be suppressed.
     * - `false` means they should appear.
     * - `null` means that the default applies, where wildcard suppression/appearance is determined by type annotations.
     *
     * @param preserveAnnotations Whether annotations from the original [KaType] should be included in the resulting [PsiType] with an
     * appropriate conversion.
     *
     * @param allowNonJvmPlatforms Whether the [PsiType] should be computed even for non-JVM modules. The flag provides no validity
     * guarantees – the returned type may be unresolvable from Java, or `null`.
     *
     * @since Kotlin 2.1.20 and IntelliJ IDEA 2025.1
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.components.asPsiType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.asPsiType(useSitePosition, allowErrorTypes, mode, isAnnotationMethod, suppressWildcards, " +
                    "preserveAnnotations, allowNonJvmPlatforms)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.components.asPsiType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.asPsiType(
        useSitePosition: PsiElement,
        allowErrorTypes: Boolean,
        mode: KaTypeMappingMode = KaTypeMappingMode.DEFAULT,
        isAnnotationMethod: Boolean = false,
        suppressWildcards: Boolean? = null,
        preserveAnnotations: Boolean = true,
        allowNonJvmPlatforms: Boolean = false,
    ): PsiType?

    /**
     * Converts the given [PsiType] to a [KaType] in the context of the [useSitePosition].
     *
     * [useSitePosition] clarifies how to resolve some parts of the [PsiType]. For instance, it can be used to collect type parameters and
     * apply them during the conversion.
     *
     * @receiver The [PsiType] to be converted.
     *
     * @return The converted [KaType], or `null` if conversion is not possible. For example, [PsiType] might not be resolvable.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.javaInterop.asKaType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.asKaType(useSitePosition)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.javaInterop.asKaType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun PsiType.asKaType(useSitePosition: PsiElement): KaType?

    /**
     * Convert the given [KaType] to a JVM type descriptor with the [KaTypeMappingMode.DEFAULT].
     * To learn more about JVM descriptors, check out the
     * [JVM specification](https://docs.oracle.com/javase/specs/jvms/se24/html/jvms-4.html#jvms-4.3).
     *
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.javaInterop.mapToJvmTypeDescriptor' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.mapToJvmTypeDescriptor()",
            imports = [
                "org.jetbrains.kotlin.analysis.api.javaInterop.mapToJvmTypeDescriptor",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.mapToJvmTypeDescriptor(): String

    /**
     * Whether the given [KaType] is backed by a single JVM primitive type.
     *
     * This is `true` for non-nullable primitive types and for non-nullable inline value class types whose single underlying property is
     * primitive-backed, recursively. It is `false` for nullable types, regular reference types, and types without a single primitive-backed
     * representation.
     *
     * Only the inline representation counts. A full value class is compiled as a regular class on the JVM, so it is never
     * primitive-backed, even with exactly one primary property; see [org.jetbrains.kotlin.analysis.api.symbols.KaNamedClassSymbol.isInline].
     *
     * This property describes the type's underlying representation. It does not imply that every use of the type is emitted as a JVM
     * primitive, as boxing can still be required by the use-site context.
     *
     * For non-JVM modules, the result describes the equivalent JVM representation inferred from the Kotlin declaration.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.javaInterop.isPrimitiveBacked' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isPrimitiveBacked",
            imports = [
                "org.jetbrains.kotlin.analysis.api.javaInterop.isPrimitiveBacked",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaType.isPrimitiveBacked: Boolean

    /**
     * A [KaNamedClassSymbol] for the given [PsiClass], or `null` for anonymous classes, local classes, type parameters (which are also
     * [PsiClass]es), and Kotlin light classes.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.javaInterop.namedClassSymbol' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.namedClassSymbol",
            imports = [
                "org.jetbrains.kotlin.analysis.api.javaInterop.namedClassSymbol",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val PsiClass.namedClassSymbol: KaNamedClassSymbol?

    /**
     * A [KaCallableSymbol] for the given [PsiMember] method or field, or `null` for local declarations and Kotlin light classes.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.javaInterop.callableSymbol' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.callableSymbol",
            imports = [
                "org.jetbrains.kotlin.analysis.api.javaInterop.callableSymbol",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val PsiMember.callableSymbol: KaCallableSymbol?

    /**
     * The containing JVM class name for the given [KaCallableSymbol].
     *
     * The property works for both source and library declarations.
     * The JVM class name is a fully qualified name separated by dots, such as `foo.bar.Baz.Companion`.
     *
     * Applicable only to JVM modules, and common modules with JVM targets.
     * [containingJvmClassName] is always `null` all other kinds of modules.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.javaInterop.containingJvmClassName' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.containingJvmClassName",
            imports = [
                "org.jetbrains.kotlin.analysis.api.javaInterop.containingJvmClassName",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaCallableSymbol.containingJvmClassName: String?

}

/**
 * Converts the given [KaType] to a [PsiType] in the context of the [useSitePosition].
 *
 * [PsiType] is JVM conception, so this method will return `null` for non-JVM platforms, unless [allowNonJvmPlatforms] is set.
 *
 * @receiver The [KaType] to convert.
 *
 * @param useSitePosition Determines whether the given [KaType] needs to be approximated.
 * For instance, if the given type is local but the use site is in the same local scope, we do not need to approximate the local type.
 * However, when exposed to the public as a return type, the resulting type must be approximated accordingly.
 *
 * @param allowErrorTypes Determines whether the [KaType] should still be converted if it contains an error type. When this option is
 * `false`, the result will be `null` if the [KaType] contains an error type. When `true`, erroneous types will be replaced with the
 * `error.NonExistentClass` type.
 *
 * @param suppressWildcards Indicates whether wildcards in type arguments should be suppressed. This option works similar to adding a
 * [JvmSuppressWildcards] annotation to the containing declaration.
 *
 * - `true` means they should be suppressed.
 * - `false` means they should appear.
 * - `null` means that the default applies, where wildcard suppression/appearance is determined by type annotations.
 *
 * @param preserveAnnotations Whether annotations from the original [KaType] should be included in the resulting [PsiType] with an
 * appropriate conversion.
 *
 * @param allowNonJvmPlatforms Whether the [PsiType] should be computed even for non-JVM modules. The flag provides no validity
 * guarantees – the returned type may be unresolvable from Java, or `null`.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@KaExperimentalApi
context(session: KaSession)
public fun KaType.asPsiType(
    useSitePosition: PsiElement,
    allowErrorTypes: Boolean,
    mode: KaTypeMappingMode = KaTypeMappingMode.DEFAULT,
    isAnnotationMethod: Boolean = false,
    suppressWildcards: Boolean? = null,
    preserveAnnotations: Boolean = true,
    allowNonJvmPlatforms: Boolean = false,
): PsiType? {
    return with(session) {
        asPsiType(
            useSitePosition = useSitePosition,
            allowErrorTypes = allowErrorTypes,
            mode = mode,
            isAnnotationMethod = isAnnotationMethod,
            suppressWildcards = suppressWildcards,
            preserveAnnotations = preserveAnnotations,
            allowNonJvmPlatforms = allowNonJvmPlatforms,
        )
    }
}

/**
 * A [KaNamedClassSymbol] for the given [PsiClass], or `null` for anonymous classes, local classes, type parameters (which are also
 * [PsiClass]es), and Kotlin light classes.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.javaInterop' endpoint instead.",
    replaceWith = ReplaceWith("this.namedClassSymbol", "org.jetbrains.kotlin.analysis.api.javaInterop.namedClassSymbol"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val PsiClass.namedClassSymbol: KaNamedClassSymbol?
    get() = with(session) { namedClassSymbol }

/**
 * A [KaCallableSymbol] for the given [PsiMember] method or field, or `null` for local declarations and Kotlin light classes.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.javaInterop' endpoint instead.",
    replaceWith = ReplaceWith("this.callableSymbol", "org.jetbrains.kotlin.analysis.api.javaInterop.callableSymbol"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val PsiMember.callableSymbol: KaCallableSymbol?
    get() = with(session) { callableSymbol }
