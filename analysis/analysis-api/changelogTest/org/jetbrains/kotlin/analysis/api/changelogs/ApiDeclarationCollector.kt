/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs

import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KA_EXPERIMENTAL_API
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KA_IDE_API
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KA_IMPLEMENTATION_DETAIL
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KA_NON_PUBLIC_API
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KA_PLATFORM_INTERFACE
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblem
import org.jetbrains.kotlin.hasAnnotation
import org.jetbrains.kotlin.isPubliclyVisible
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtAnonymousInitializer
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.KtParameter
import java.io.File

private const val INTERNALS_PACKAGE = "org.jetbrains.kotlin.analysis.api.internals"

/**
 * Collects the public declarations of the Analysis API sources as [ApiDeclaration]s, containers before their members,
 * with their `@since` tags checked against [current], the releases the current branch is bundled into;
 * the problems found are kept in [problems].
 * The `internals` packages and the `@KaImplementationDetail` declarations, which are not meant to be called by users, are left out,
 * the latter checked for the tags they must not carry.
 */
internal class ApiDeclarationCollector(private val current: ApiAvailability) {
    /** The declarations collected so far, containers before their members. */
    val declarations: List<ApiDeclaration>
        field = mutableListOf<ApiDeclaration>()

    /** The problems found so far. */
    val problems: List<SinceTagProblem>
        field = mutableListOf<SinceTagProblem>()

    /** Collects the public declarations of [psiFile], read from [file]. */
    fun collect(psiFile: KtFile, file: File) {
        val packageName = psiFile.packageFqName.asString()
        if (packageName == INTERNALS_PACKAGE || packageName.startsWith("$INTERNALS_PACKAGE.")) return

        for (declaration in psiFile.declarations) {
            collectDeclaration(declaration, container = null, file)
        }
    }

    /** Checks [declaration] and its public nested declarations, and collects them. */
    private fun collectDeclaration(declaration: KtDeclaration, container: ApiDeclaration?, file: File) {
        if (declaration is KtAnonymousInitializer || !declaration.isPubliclyVisible) return

        if (declaration.hasAnnotation(KA_IMPLEMENTATION_DETAIL)) {
            checkImplementationDetail(declaration)
            return
        }

        val node = add(declaration, file, container, declaration.sinceTag(current, problems::add), canCarryTag = true)
        val hasPublicConstructor = (declaration as? KtClassOrObject)?.hasPublicPrimaryConstructor == true
        for (nested in declaration.nestedDeclarations) {
            if (nested is KtParameter && hasPublicConstructor) {
                if (nested.isPubliclyVisible) {
                    checkConstructorProperty(nested)
                    add(nested, file, node, SinceTagStatus.Untagged, canCarryTag = false)
                }
            } else {
                collectDeclaration(nested, node, file)
            }
        }
    }

    /** Adds the declaration; an override, which inherits its availability, and a companion object get no changelog id. */
    private fun add(
        declaration: KtDeclaration,
        file: File,
        container: ApiDeclaration?,
        ownTag: SinceTagStatus,
        canCarryTag: Boolean,
    ): ApiDeclaration {
        val isRecorded = !declaration.hasModifier(KtTokens.OVERRIDE_KEYWORD) &&
                !(declaration is KtObjectDeclaration && declaration.isCompanion())
        val node = ApiDeclaration(
            declaration = declaration,
            file = file,
            container = container,
            id = DeclarationId.of(declaration).takeIf { isRecorded },
            ownTag = ownTag,
            canCarryTag = canCarryTag,
            markers = declaration.markers(),
            deprecation = declaration.deprecationLevel(),
        )
        declarations += node
        return node
    }

    /**
     * A property declared in a public primary constructor appears together with the constructor,
     * which shares the releases of the class, so the property must not have a tag of its own.
     */
    private fun checkConstructorProperty(parameter: KtParameter) {
        if (parameter.hasSinceTag()) {
            problems += SinceTagProblem.ConstructorPropertyWithTag(parameter.presentableName())
        }
    }

    /** Checks that neither [declaration], an implementation detail, nor anything nested in it carries a `@since` tag. */
    private fun checkImplementationDetail(declaration: KtDeclaration) {
        if (declaration.hasSinceTag()) {
            problems += SinceTagProblem.ImplementationDetailWithTag(declaration.presentableName())
        }
        for (nested in declaration.nestedDeclarations) {
            checkImplementationDetail(nested)
        }
    }
}

/**
 * The declarations nested in the declaration which belong to its shape: the properties declared in the primary constructor of a class,
 * then its members. An enum entry has none: the members of an entry body are not a part of the API surface.
 */
private val KtDeclaration.nestedDeclarations: List<KtDeclaration>
    get() {
        if (this is KtEnumEntry || this !is KtClassOrObject) return emptyList()
        return primaryConstructorParameters.filter { it.hasValOrVar() } + declarations
    }

/**
 * Whether the primary constructor of the class is a part of the API:
 * interfaces and objects have none, and the constructors of sealed and enum classes cannot be called by users.
 */
private val KtClassOrObject.hasPublicPrimaryConstructor: Boolean
    get() {
        if (this !is KtClass || isInterface() || isEnum() || isSealed()) return false
        val constructor = primaryConstructor ?: return false
        return constructor.isPubliclyVisible &&
                !constructor.hasModifier(KtTokens.PROTECTED_KEYWORD) &&
                !constructor.hasAnnotation(KA_IMPLEMENTATION_DETAIL)
    }

/** The markers the changelogs track, from the declaration's own annotations. */
private fun KtDeclaration.markers(): Set<ApiMarker> = buildSet {
    if (hasAnnotation(KA_EXPERIMENTAL_API)) add(ApiMarker.EXPERIMENTAL)
    if (hasAnnotation(KA_NON_PUBLIC_API)) add(ApiMarker.NON_PUBLIC)
    if (hasAnnotation(KA_IDE_API)) add(ApiMarker.IDE_ONLY)
    if (hasAnnotation(KA_PLATFORM_INTERFACE)) add(ApiMarker.PLATFORM)
}

/** The level of the declaration's own `@Deprecated` annotation, or `null` without one. */
private fun KtDeclaration.deprecationLevel(): DeprecationLevel? {
    val entry = annotationEntries.firstOrNull { it.shortName?.asString() == "Deprecated" } ?: return null
    val arguments = entry.valueArguments
    val levelArgument = arguments.firstOrNull { it.getArgumentName()?.asName?.asString() == "level" }
        ?: arguments.getOrNull(2)?.takeIf { !it.isNamed() }
    val text = levelArgument?.getArgumentExpression()?.text ?: return DeprecationLevel.WARNING
    return DeprecationLevel.entries.firstOrNull { text == it.name || text.endsWith(".${it.name}") }
        ?: error("Unsupported '@Deprecated' level '$text' of ${presentableName()}; write 'level = DeprecationLevel.X'")
}
