// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// ISSUE: KT-90185

interface I {
    companion {
        @JvmOverloads
        fun withDefaults(a: Int = 1, b: Int = 2) = a + b

        @JvmOverloads
        internal fun internalFun(a: Int = 1) = a

        <!OVERLOADS_PRIVATE!>@JvmOverloads<!>
        private fun privateFun(a: Int = 1) = a

        <!OVERLOADS_WITHOUT_DEFAULT_ARGUMENTS!>@JvmOverloads<!>
        fun withoutDefaults(a: Int) = a
    }
}

fun interface FunInterface {
    fun run()

    companion {
        @JvmOverloads
        fun withDefaults(a: Int = 1) = a
    }
}

/* GENERATED_FIR_TAGS: additiveExpression, functionDeclaration, integerLiteral, interfaceDeclaration */
