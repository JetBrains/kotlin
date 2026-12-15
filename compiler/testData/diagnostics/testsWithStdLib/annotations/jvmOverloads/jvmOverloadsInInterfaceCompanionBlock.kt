// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +CompanionBlocks +CompanionExtensions
// ISSUE: KT-90185

interface I {
    companion {
        <!OVERLOADS_INTERFACE!>@JvmOverloads<!>
        fun withDefaults(a: Int = 1, b: Int = 2) = a + b

        <!OVERLOADS_INTERFACE!>@JvmOverloads<!>
        internal fun internalFun(a: Int = 1) = a

        <!OVERLOADS_INTERFACE!>@JvmOverloads<!>
        private fun privateFun(a: Int = 1) = a

        <!OVERLOADS_INTERFACE!>@JvmOverloads<!>
        fun withoutDefaults(a: Int) = a
    }
}

fun interface FunInterface {
    fun run()

    companion {
        <!OVERLOADS_INTERFACE!>@JvmOverloads<!>
        fun withDefaults(a: Int = 1) = a
    }
}

/* GENERATED_FIR_TAGS: additiveExpression, functionDeclaration, integerLiteral, interfaceDeclaration */
