sealed class Expression

sealed class Literal : Expression()
class IntLiteral(val value: Int) : Literal()
object NullLiteral : Literal()

class Sum(val left: Expression, val right: Expression) : Expression()

fun test(expression: Expression) {
    <caret>when (expression) {
        is IntLiteral -> {}
    }
}
