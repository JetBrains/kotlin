// WITH_FIR_TEST_COMPILER_PLUGIN
// SKIP_WHEN_OUT_OF_CONTENT_ROOT
// MEMBER_NAME_FILTER: Companion

// FILE: first.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface First

class Outer {
    object Mid {
        @WithCompanion(First::class)
        class Owner
    }
}

// FILE: second.kt
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

interface Second

class Outer {
    object Mid {
        @WithCompanion(Second::class)
        class Ow<caret>ner
    }
}
