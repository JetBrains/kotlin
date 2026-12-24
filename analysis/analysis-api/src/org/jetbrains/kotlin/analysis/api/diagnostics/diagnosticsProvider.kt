/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.diagnostics

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.internals.internals
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile

/**
 * Returns the [diagnostics][KaDiagnostics] reported on the given [PsiElement].
 *
 * By default, the query covers the element and all its descendants: it yields exactly those diagnostics of the containing file whose
 * [psi][KaDiagnosticWithPsi.psi] is inside the element, so `file.diagnostics()` covers the whole file. [KaDiagnostics.directOnly] narrows
 * the query to the element itself. Diagnostics reported on a containing element are never included, even if they concern the given element
 * (e.g., a diagnostic about a member might be reported on its containing class).
 *
 * The element can be any PSI element of a [KtFile], not only a [KtElement]: some diagnostics are reported on leaf elements, such as
 * a spread operator or a modifier keyword. The query yields no diagnostics for an element of a non-Kotlin file.
 *
 * The result is computed lazily, and only as far as it is iterated. See [KaDiagnostics] for the defaults and for the ways to adjust them.
 *
 * #### Example
 *
 * ```kotlin
 * for (diagnostic in file.diagnostics()) {
 *     handle(diagnostic)
 * }
 * ```
 *
 * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
 */
context(session: KaSession)
public fun PsiElement.diagnostics(): KaDiagnostics {
    @OptIn(KaImplementationDetail::class)
    return internals.diagnosticProvider.diagnostics(this)
}

/**
 * Returns the [diagnostics][KaDiagnostics] reported on the given [KtElement].
 *
 * Deprecated: Kept for binary compatibility. The [PsiElement] overload of [diagnostics] has the same contract and covers all PSI elements.
 */
@Deprecated(
    "Kept for binary compatibility. Use the 'PsiElement' overload of 'diagnostics' instead.",
    level = DeprecationLevel.HIDDEN,
)
context(session: KaSession)
public fun KtElement.diagnostics(): KaDiagnostics {
    @OptIn(KaImplementationDetail::class)
    return internals.diagnosticProvider.diagnostics(this)
}
