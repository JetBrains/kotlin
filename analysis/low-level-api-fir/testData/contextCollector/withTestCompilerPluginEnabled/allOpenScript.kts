// WITH_FIR_TEST_COMPILER_PLUGIN

import org.jetbrains.kotlin.plugin.sandbox.AllOpen

@AllOpen
class Base {
    fun foo() {
        <expr>1</expr>
    }
}
