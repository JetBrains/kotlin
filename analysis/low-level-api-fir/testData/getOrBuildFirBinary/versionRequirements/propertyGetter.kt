// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtPropertyAccessor
// RENDER_VERSION_REQUIREMENTS
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package test

import kotlin.internal.RequireKotlin

@RequireKotlin("9.9")
val property: Int
    get() = 0
