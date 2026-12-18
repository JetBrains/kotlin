/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.khint

import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.getDeprecation
import org.jetbrains.kotlin.fir.declarations.isDeprecationLevelHidden
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.resolve.scope
import org.jetbrains.kotlin.fir.scopes.CallableCopyTypeCalculator
import org.jetbrains.kotlin.fir.scopes.collectAllFunctions
import org.jetbrains.kotlin.fir.scopes.collectAllProperties
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeTypeParameterType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.renderReadable
import org.jetbrains.kotlin.fir.types.typeContext
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds what to write instead of a name that did not resolve. Every function returns the text of the hint, or `null` when
 * there is nothing certain enough to say: a wrong hint costs more than a missing one.
 *
 * The texts follow `docs/diagnostic_message_style_guide.md`.
 */
class HintFinder(private val session: FirSession, private val classpath: ClasspathIndex) {

    /** The hints that repeat for every use of a type or of a name, see [once]. */
    private val reported: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun forUnresolvedName(name: String, receiver: ConeKotlinType?, scopes: ScopeSession): String? {
        val topLevel = topLevelCallablesNamed(name).filter { it.fitsReceiver(receiver) }
        topLevel.firstNotNullOfOrNull { it.hiddenMessage() }?.let { return it }
        importHint(topLevel.filterNot { it.isDeprecationLevelHidden(session) }.map { it.callableId!!.asSingleFqName().asString() })
            ?.let { return it }

        if (receiver == null) return if (name.first().isUpperCase()) forUnresolvedClass(name) else null

        val members = membersOf(receiver, scopes)
        val similar = (members + extensionsSimilarTo(name, receiver)).filter { similar(name, it.name.asString()) }.closestTo(name)
        if (similar.isNotEmpty()) return "similar members of '${receiver.renderReadable()}': ${similar.render()}."

        // Nothing close: list what the type offers, so that nobody has to open the jar. The types everybody knows are too large for that.
        val id = receiver.classId?.asFqNameString() ?: return null
        if (id.startsWith("kotlin.") || id.startsWith("java.") || members.isEmpty()) return null
        val extensions = libraryExtensionsOf(receiver)
            .joinToString("") { " Extension '${it.signature()}' needs 'import ${it.callableId!!.asSingleFqName()}'." }
        return once("members of '${receiver.renderReadable()}': ${members.render()}.$extensions")
    }

    /** An import that resolves to nothing: the declaration is in another package of the library, or the library never had it. */
    fun forImport(name: FqName): String? {
        val pkg = name.parent()
        val short = name.shortName()
        // The imports that resolve come first: valid code must not pay for the package list.
        if (session.symbolProvider.getClassLikeSymbolByClassId(ClassId.topLevel(name)) != null) return null
        if (session.symbolProvider.getTopLevelCallableSymbols(pkg, short).isNotEmpty()) return null
        if (pkg.asString() !in allPackages) return null // A nested class, a member of an object, or a missing dependency.

        // Only the same library is searched: a declaration with this name somewhere else is a coincidence.
        val root = libraryRoot(pkg)
        val declared = allPackages.filter { it == root || it.startsWith("$root.") }.flatMap { other ->
            val callables = session.symbolProvider.symbolNamesProvider.getTopLevelCallableNamesInPackage(FqName(other)).orEmpty()
            (classpath.classesIn(other) + callables.map { it.asString() }).map { "$other.$it" }
        }.distinct()
        importHint(declared.filter { it.substringAfterLast('.') == short.asString() })?.let { return once(it) }
        if (declared.isEmpty()) return null
        val nearest = declared.sortedBy { distance(short.asString(), it.substringAfterLast('.')) }.take(MAX_NAMES)
        return once("'$root' declares " + nearest.joinToString { "'$it'" } + more(declared.size - MAX_NAMES) + ".")
    }

    fun forUnresolvedClass(name: String): String? = importHint(classpath.classesNamed(name) + sourceClassesNamed(name))?.let(::once)

    /** The classes of the module itself: they are not in the classpath yet. */
    private fun sourceClassesNamed(name: String): List<String> {
        val sources = session.firProvider.symbolProvider.symbolNamesProvider
        val identifier = Name.identifier(name)
        return sources.getPackageNames().orEmpty().sorted()
            .filter { identifier in sources.getTopLevelClassifierNamesInPackage(FqName(it)).orEmpty() }
            .map { if (it.isEmpty()) name else "$it.$name" }
    }

    /**
     * A call that its only candidate rejects: the declaration says what the call has to look like.
     * With several candidates, the built-in error lists them already.
     */
    fun forRejectedCandidate(candidates: List<FirCallableSymbol<*>>): String? =
        candidates.distinct().singleOrNull()?.let { once("declared as '${it.signature()}'.") }

    private fun importHint(qualifiedNames: Collection<String>): String? {
        val names = qualifiedNames.distinct()
        return when (names.size) {
            0 -> null
            1 -> "add 'import ${names.single()}'."
            else -> "add one of " + names.take(MAX_IMPORTS).joinToString { "'import $it'" } + more(names.size - MAX_IMPORTS) + "."
        }
    }

    /** The same hint at every use of a type only costs the reader time, and an agent tokens. */
    private fun once(hint: String): String? = hint.takeIf { reported.add(it) }

    /** `org.example.lib.util` -> `org.example.lib`. There is no library boundary to ask for; three segments are the usual group and name. */
    private fun libraryRoot(pkg: FqName): String = pkg.pathSegments().take(3).joinToString(".")

    private val allPackages: Set<String> by lazy {
        classpath.packages + session.firProvider.symbolProvider.symbolNamesProvider.getPackageNames().orEmpty()
    }

    private fun topLevelCallablesNamed(name: String): List<FirCallableSymbol<*>> =
        allPackages.flatMap { session.symbolProvider.getTopLevelCallableSymbols(FqName(it), Name.identifier(name)) }
            .filter { it.resolvedStatus.visibility == Visibilities.Public }

    /** A typo has one or two plausible originals. Everything else that matched is noise. */
    private fun List<FirCallableSymbol<*>>.closestTo(name: String): List<FirCallableSymbol<*>> {
        val byDistance = map { it.name.asString() }.distinct().sortedBy { distance(name, it) }
        val best = distance(name, byDistance.firstOrNull() ?: return emptyList())
        val names = byDistance.take(MAX_SIMILAR_NAMES).filter { distance(name, it) <= best + 2 }
        return filter { it.name.asString() in names }.sortedBy { names.indexOf(it.name.asString()) }
    }

    /** The extensions that need no import, and the ones declared next to the receiver. */
    private fun extensionsSimilarTo(name: String, receiver: ConeKotlinType): List<FirCallableSymbol<*>> {
        val provider = session.symbolProvider
        val packages = DEFAULT_IMPORTS + listOfNotNull(receiver.classId?.packageFqName?.asString())
        return packages.distinct().map(::FqName).flatMap { pkg ->
            provider.symbolNamesProvider.getTopLevelCallableNamesInPackage(pkg).orEmpty()
                .filter { similar(name, it.asString()) }
                .flatMap { provider.getTopLevelCallableSymbols(pkg, it) }
        }.filter { it.resolvedReceiverType != null && it.fitsReceiver(receiver) && it.resolvedStatus.visibility == Visibilities.Public }
            .filterNot { it.isDeprecationLevelHidden(session) }
            .distinctBy { it.signature() }
    }

    /** The extensions for [receiver] in any package of the library that declares it. */
    private fun libraryExtensionsOf(receiver: ConeKotlinType): List<FirCallableSymbol<*>> {
        val classId = receiver.classId ?: return emptyList()
        if (classId.packageFqName.isRoot) return emptyList()
        val root = libraryRoot(classId.packageFqName)
        val provider = session.symbolProvider
        return allPackages.filter { it == root || it.startsWith("$root.") }.sorted().map(::FqName).flatMap { pkg ->
            provider.symbolNamesProvider.getTopLevelCallableNamesInPackage(pkg).orEmpty().sorted()
                .flatMap { provider.getTopLevelCallableSymbols(pkg, it) }
        }.filter { it.resolvedReceiverType?.classId == classId && it.resolvedStatus.visibility == Visibilities.Public }
            .take(MAX_SIGNATURES)
    }

    private fun FirCallableSymbol<*>.fitsReceiver(receiver: ConeKotlinType?): Boolean {
        val expected = resolvedReceiverType ?: return receiver == null
        if (receiver == null) return false
        if (expected is ConeTypeParameterType) return true
        val id = expected.classId ?: return false
        return receiver.classId == id || session.typeContext.run { receiver.anySuperTypeConstructor { (it as? ConeKotlinType)?.classId == id } }
    }

    /** `@Deprecated(level = HIDDEN)` is how a library keeps a removed declaration for binary compatibility; its message names the replacement. */
    private fun FirCallableSymbol<*>.hiddenMessage(): String? {
        if (!isDeprecationLevelHidden(session)) return null
        val message = getDeprecation(session, null)?.getMessage(session).orEmpty().trim()
        return "'$name' is deprecated and hidden." + if (message.isEmpty()) "" else " $message" + if (message.endsWith('.')) "" else "."
    }

    private fun membersOf(type: ConeKotlinType, scopes: ScopeSession): List<FirCallableSymbol<*>> {
        val scope = type.scope(session, scopes, CallableCopyTypeCalculator.DoNothing, FirResolvePhase.STATUS) ?: return emptyList()
        return (scope.collectAllFunctions() + scope.collectAllProperties())
            .filter { it.resolvedStatus.visibility == Visibilities.Public && it.name.asString() !in ANY_MEMBERS }
            .filterNot { it.isDeprecationLevelHidden(session) }
    }

    private fun List<FirCallableSymbol<*>>.render(): String =
        take(MAX_SIGNATURES).joinToString { "'${it.signature()}'" } + more(size - MAX_SIGNATURES)

    private fun more(count: Int): String = if (count > 0) " and $count more" else ""

    private fun FirCallableSymbol<*>.signature(): String {
        val result = resolvedReturnType.renderReadable()
        return when (this) {
            is FirConstructorSymbol -> "${resolvedReturnType.classId?.shortClassName}(${parameters()})"
            is FirFunctionSymbol<*> -> "fun $name(${parameters()})" + if (result == "Unit") "" else ": $result"
            else -> "val $name: $result"
        }
    }

    private fun FirFunctionSymbol<*>.parameters(): String = valueParameterSymbols.joinToString {
        "${it.name}: ${it.resolvedReturnType.renderReadable()}" + if (it.hasDefaultValue) " = ..." else ""
    }

    private companion object {
        const val MAX_SIMILAR_NAMES = 2
        const val MAX_SIGNATURES = 8
        const val MAX_NAMES = 6
        const val MAX_IMPORTS = 4
        val DEFAULT_IMPORTS = listOf("kotlin", "kotlin.collections", "kotlin.sequences", "kotlin.text", "kotlin.ranges", "kotlin.io")
        val ANY_MEMBERS = setOf("equals", "hashCode", "toString")
    }
}

/** A typo, or one name made of words of the other: `add` and `addItem`. */
internal fun similar(a: String, b: String): Boolean {
    if (minOf(a.length, b.length) >= 3 && (words(a).containsAll(words(b)) || words(b).containsAll(words(a)))) return true
    return distance(a.lowercase(), b.lowercase()) <= maxOf(a.length, b.length) / 3
}

private val WORD_START = Regex("(?=[A-Z])|_")

private fun words(name: String): List<String> = name.split(WORD_START).map { it.lowercase() }.filter { it.isNotEmpty() }

/** The number of edits between two names; two swapped letters (`frist`) are one edit. */
internal fun distance(a: String, b: String): Int {
    var beforePrevious = IntArray(0)
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val current = IntArray(b.length + 1).also { it[0] = i + 1 }
        for (j in b.indices) {
            current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            if (i > 0 && j > 0 && a[i] == b[j - 1] && a[i - 1] == b[j]) {
                current[j + 1] = minOf(current[j + 1], beforePrevious[j - 1] + 1)
            }
        }
        beforePrevious = previous
        previous = current
    }
    return previous[b.length]
}
