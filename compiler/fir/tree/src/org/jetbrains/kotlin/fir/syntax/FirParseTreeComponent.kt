/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.syntax

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.FirSessionComponent
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.syntax.NoParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.SourcesToPathsMapper
import org.jetbrains.kotlin.syntax.SyntaxService

/**
 * Holds what depends on the parse tree that the sources of a [FirSession] are built from: the [parseTreeKind] and
 * the [sourcesToPathsMapper] created for it.
 * The kind must match the kind of source elements produced by the raw FIR builder used for the session's sources.
 *
 * The component is registered only for source sessions (in the CLI, the kind is selected by `parseTreeKind` of the configuration);
 * the Analysis API always uses the PSI kind.
 *
 * The set of the kinds is expected to shrink:
 * - The CLI doesn't use the PSI kind anymore (KT-86283), but PSI-based script compilation and some tests still do (KT-91411).
 *   Once they're migrated, it stays for the Analysis API only.
 * - The LightTree kind will be dropped once the KMP kind becomes the default.
 */
class FirParseTreeComponent(val parseTreeKind: ParseTreeKind) : FirSessionComponent {
    init {
        require(parseTreeKind !== NoParseTreeKind) { "The sources of a session must be linked to a parse tree" }
    }

    val sourcesToPathsMapper: SourcesToPathsMapper = parseTreeKind.createSourcesToPathsMapper()
}

private val FirSession.parseTreeComponent: FirParseTreeComponent by FirSession.Companion.sessionComponentAccessor()

/**
 * The kind of the parse tree that the sources of the session are built from.
 */
val FirSession.parseTreeKind: ParseTreeKind
    get() = parseTreeComponent.parseTreeKind

/**
 * Maps the source elements of the session to the paths of their files.
 */
val FirSession.sourcesToPathsMapper: SourcesToPathsMapper
    get() = parseTreeComponent.sourcesToPathsMapper

/**
 * The syntax service for the parse tree of the session's sources.
 */
val FirSession.syntaxService: SyntaxService<*>
    get() = parseTreeKind.syntaxService

/**
 * Runs [block] with the syntax-specific operations on source elements available:
 * ```
 * val defaultValueSource = withSyntax { parameter.source?.findDefaultValueSource() }
 * ```
 */
context(sessionHolder: SessionHolder)
inline fun <R> withSyntax(block: SyntaxService<*>.() -> R): R = sessionHolder.session.syntaxService.block()
