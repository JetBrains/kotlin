// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtPropertyAccessor
// DECLARATION_INDEX: 1
// RENDER_VERSION_REQUIREMENTS
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package test

import kotlin.internal.RequireKotlin

@RequireKotlin("9.9")
var property: Int
    get() = 0
    set(value) {}
