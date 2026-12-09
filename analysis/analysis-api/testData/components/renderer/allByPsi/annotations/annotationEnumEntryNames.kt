// FILE: main.kt
enum class Choice { `when`, `with space`, PLAIN }

class Outer {
    enum class `class` { `object` }
}

annotation class Tag(val choice: Choice)

annotation class Tags(val choices: Array<Choice>, val nested: Outer.`class`, val java: JavaChoice)

annotation class Container(val tag: Tag)

@Tag(Choice.`when`)
class Escaped

@Tag(Choice.PLAIN)
class Plain

@Tags(choices = [Choice.`with space`, Choice.`when`, Choice.PLAIN], nested = Outer.`class`.`object`, java = JavaChoice.`in`)
class EscapedInArrayAndQualifier

@Tags(choices = [], nested = Outer.`class`.`object`, java = JavaChoice.REGULAR)
class PlainJava

@Container(Tag(Choice.`when`))
class EscapedInNestedAnnotation

// FILE: JavaChoice.java
public enum JavaChoice {
    in, REGULAR
}
