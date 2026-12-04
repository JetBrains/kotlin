// WITH_FIR_TEST_COMPILER_PLUGIN
// SKIP_WHEN_OUT_OF_CONTENT_ROOT
package pack

import org.jetbrains.kotlin.plugin.sandbox.WithCompanion

class Outer {
    interface Base {
        fun value(): String = "OK"
    }

    object Mid {
        @WithCompanion(Base::class)
        class Owner {
            companion obj<caret>ect
        }
    }
}
