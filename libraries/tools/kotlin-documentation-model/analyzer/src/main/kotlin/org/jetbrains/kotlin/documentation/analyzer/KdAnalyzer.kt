/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.documentation.KdBundle
import org.jetbrains.kotlin.documentation.KDM_SCHEMA_VERSION
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.documentation.analyzer.internal.DeclarationsMatcher
import org.jetbrains.kotlin.documentation.analyzer.internal.DocumentableConverter
import org.jetbrains.kotlin.documentation.analyzer.internal.buildDokkaConfiguration
import org.jetbrains.kotlin.documentation.analyzer.internal.runDokkaAnalysis
import org.jetbrains.kotlin.documentation.analyzer.internal.checkElementIds

/**
 * Analyzes the given Kotlin (Multiplatform) [sourceSets] and produces a [KdBundle] describing their public API
 * surface.
 *
 * The underlying analysis (currently backed by Dokka) is an implementation detail: callers only see [sourceSets]
 * as input and [KdBundle] as output.
 */
public fun generateDocumentationBundle(
    moduleName: String,
    sourceSets: List<KdAnalyzerSourceSet>,
    filters: KdAnalyzerFilters = KdAnalyzerFilters(),
): KdBundle {
    require(sourceSets.isNotEmpty()) { "At least one source set is required." }
    val names = sourceSets.map { it.name }
    require(names.size == names.toSet().size) { "Source set names must be unique, got: $names" }
    for (sourceSet in sourceSets) {
        require(sourceSet.dependsOn.all { it in names }) {
            "Source set '${sourceSet.name}' depends on unknown source set(s): ${sourceSet.dependsOn - names.toSet()}"
        }
    }

    val configuration = buildDokkaConfiguration(moduleName, sourceSets, filters)
    return runDokkaAnalysis(configuration) { module, context ->
        DocumentableConverter(sourceSets, module, context).convert().also { it.checkElementIds() }
    }
        ?: KdBundle(schemaVersion = KDM_SCHEMA_VERSION, fragments = emptyList(), expectActualMappings = emptyList())
}

/**
 * Filters declarations of the whole documentation bundle.
 *
 * A declaration is included when it passes [visibilities] and the pattern filters below.
 * Exclusion filters have priority over inclusion filters. If no inclusion filters are configured,
 * every declaration that is not excluded is included.
 *
 * Declaration names are fully qualified and use dots as separators, including nested class names.
 * Declaration name patterns match only class-like declarations (classes, objects, interfaces, type aliases),
 * including nested ones, and top-level declarations. Members of class-like declarations are never matched by name.
 * Annotation patterns match all declarations, including members.
 *
 * A member also considers the names and annotations of the class-like declaration it is documented in and of
 * the containers of that declaration, so a class-level pattern or annotation includes all members of that class.
 * Inherited members are considered in the context of the class that inherits them, not the class that declares them.
 *
 * If an included annotation matches a member but not its class-like container, the container is retained so that
 * the member can be represented in the model. Other members of that container are filtered as usual.
 *
 * Declaration and annotation filters support the following wildcards:
 * - `**` - any number of characters, including dots;
 * - `*` - any number of characters, excluding dots;
 * - `?` - exactly one character.
 */
public class KdAnalyzerFilters(
    /**
     * Visibilities of declarations to include in the bundle.
     */
    public val visibilities: Set<KdVisibility> = defaultVisibilities,
    /**
     * Fully qualified name patterns of class-like and top-level declarations to include.
     *
     * A declaration is included if it matches one of these patterns, one of
     * [includedAnnotatedWith], or a declaration in its containing hierarchy matches one of these patterns.
     */
    public val includedDeclarations: Set<String> = emptySet(),
    /**
     * Fully qualified name patterns of class-like and top-level declarations to exclude.
     *
     * A declaration is excluded if it or a declaration in its containing hierarchy matches one of these patterns.
     */
    public val excludedDeclarations: Set<String> = emptySet(),
    /**
     * Fully qualified annotation name patterns that include declarations annotated with them.
     */
    public val includedAnnotatedWith: Set<String> = emptySet(),
    /**
     * Fully qualified annotation name patterns that exclude declarations annotated with them.
     */
    public val excludedAnnotatedWith: Set<String> = emptySet(),
) {
    internal val includedDeclarationsMatcher = DeclarationsMatcher(includedDeclarations, includedAnnotatedWith)
    internal val excludedDeclarationsMatcher = DeclarationsMatcher(excludedDeclarations, excludedAnnotatedWith)

    public companion object {
        internal val defaultVisibilities = setOf(
            KdVisibility.PUBLIC,
            KdVisibility.PROTECTED,
            KdVisibility.PACKAGE_PROTECTED,
        )
    }
}
