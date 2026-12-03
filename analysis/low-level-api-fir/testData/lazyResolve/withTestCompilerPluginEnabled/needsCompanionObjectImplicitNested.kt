// WITH_FIR_TEST_COMPILER_PLUGIN
// SKIP_WHEN_OUT_OF_CONTENT_ROOT
// MEMBER_NAME_FILTER: Companion
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

class Outer {
    interface Base {
        fun value(): String = "OK"
    }

    object Mid {
        @WithCompanion(Base::class)
        class Ow<caret>ner
    }
}
