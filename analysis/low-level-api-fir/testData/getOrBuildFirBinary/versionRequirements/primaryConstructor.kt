// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtPrimaryConstructor
// RENDER_VERSION_REQUIREMENTS
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package test

import kotlin.internal.RequireKotlin

class Foo @RequireKotlin("9.8", level = DeprecationLevel.WARNING) constructor()
