/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.scopes.impl

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionAndScopeSessionHolder
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.scopes.DelicateScopeAPI
import org.jetbrains.kotlin.fir.scopes.FirContainingNamesAwareScope
import org.jetbrains.kotlin.fir.scopes.FirDelegatingContainingNamesAwareScope
import org.jetbrains.kotlin.fir.scopes.getSingleClassifier
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassifierSymbol
import org.jetbrains.kotlin.name.Name

class FirNestedClassifierScopeWithoutSubstitution internal constructor(
    val originalScope: FirContainingNamesAwareScope,
) : FirDelegatingContainingNamesAwareScope(originalScope) {
    override fun processClassifiersByNameWithSubstitution(name: Name, processor: (FirClassifierSymbol<*>, ConeSubstitutor) -> Unit) {
        val matchedClassLikeSymbol = originalScope.getSingleClassifier(name) as? FirClassLikeSymbol<*> ?: return
        processor(matchedClassLikeSymbol, ConeSubstitutor.Empty)
    }

    @DelicateScopeAPI
    override fun withReplacedSessionOrNull(
        newSession: FirSession,
        newScopeSession: ScopeSession
    ): FirNestedClassifierScopeWithoutSubstitution? {
        return originalScope.withReplacedSessionOrNull(newSession, newScopeSession)?.let {
            FirNestedClassifierScopeWithoutSubstitution(it)
        }
    }
}

fun FirContainingNamesAwareScope.wrapNestedClassifierScopeWithoutSubstitution(): FirContainingNamesAwareScope {
    return FirNestedClassifierScopeWithoutSubstitution(this)
}

/**
 * Like [org.jetbrains.kotlin.fir.declarations.staticScope], but the nested classifier part is wrapped with
 * [wrapNestedClassifierScopeWithoutSubstitution].
 */
fun FirClass.staticScopeWithoutSubstitution(sessionHolder: SessionAndScopeSessionHolder): FirContainingNamesAwareScope? =
    scopeProvider.getStaticScope(this, sessionHolder.session, sessionHolder.scopeSession) {
        it.wrapNestedClassifierScopeWithoutSubstitution()
    }

fun FirClassSymbol<*>.staticScopeWithoutSubstitution(sessionHolder: SessionAndScopeSessionHolder): FirContainingNamesAwareScope? =
    fir.staticScopeWithoutSubstitution(sessionHolder)
