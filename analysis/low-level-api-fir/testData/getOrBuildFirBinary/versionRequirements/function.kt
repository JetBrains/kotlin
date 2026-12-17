// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// RENDER_VERSION_REQUIREMENTS
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package test

import kotlin.internal.RequireKotlin
import kotlin.internal.RequireKotlinVersionKind

@RequireKotlin("9.9", message = "Requires a newer compiler", versionKind = RequireKotlinVersionKind.COMPILER_VERSION)
@RequireKotlin("9.8", level = DeprecationLevel.HIDDEN)
fun repeatedRequirements() {}
