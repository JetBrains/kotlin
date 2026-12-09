// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-89116

import lombok.*
import lombok.experimental.*

class Some {
    var x: Int = 0

    companion object {
        <!SUSPEND_BUILDER_METHOD!>@Builder<!>
        suspend fun create(x: Int): Some = Some().apply {
            this.x = x
        }
    }
}

class Other {
    var x: Int = 0
    var y: Int = 0

    companion object {
        <!SUSPEND_BUILDER_METHOD!>@Builder<!>
        suspend fun create(x: Int): Other = Other().apply {
            this.x = x
        }

        @Builder
        fun create(x: Int, y: Int): Other = Other().apply {
            this.x = x
            this.y = y
        }
    }
}

fun test_1() {
    Some.<!UNRESOLVED_REFERENCE!>builder<!>().x(10).build()
}

fun test_2() {
    Other.builder().x(10).y(10).build()
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, functionDeclaration, integerLiteral, lambdaLiteral,
objectDeclaration, propertyDeclaration, thisExpression */
