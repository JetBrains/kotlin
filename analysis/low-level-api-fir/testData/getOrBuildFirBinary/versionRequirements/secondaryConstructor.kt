// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtSecondaryConstructor
// RENDER_VERSION_REQUIREMENTS
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package test

import kotlin.internal.RequireKotlin
import kotlin.internal.RequireKotlinVersionKind

class Foo {
    @RequireKotlin("9.7", versionKind = RequireKotlinVersionKind.API_VERSION, errorCode = 42)
    constructor(i: Int)
}
