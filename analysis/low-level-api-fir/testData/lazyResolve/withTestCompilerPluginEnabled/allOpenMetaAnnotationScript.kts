// WITH_FIR_TEST_COMPILER_PLUGIN

import org.jetbrains.kotlin.plugin.sandbox.AllOpen

@AllOpen
annotation class MyOpen

@MyOpen
class Ba<caret>se {
    fun foo() {}
}
