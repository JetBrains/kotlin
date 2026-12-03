// LANGUAGE: +RichErrors
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtClass
// MAIN_FILE_NAME: Contracts
package test

import kotlin.contracts.*

error class Foo

class Contracts {
    @OptIn(ExperimentalContracts::class)
    fun isUnion(x: Any?): Boolean {
        contract { returns(true) implies (x is (String | Foo)) }
        return x != null
    }

    @OptIn(ExperimentalContracts::class)
    fun isUnionArgument(x: Any?): Boolean {
        contract { returns(true) implies (x is List<String | Foo>) }
        return x != null
    }
}
