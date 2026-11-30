// FILE: main.kt
enum class Choice { `when`, PLAIN }

annotation class Tag(val choice: Choice)

annotation class JavaTag(val choice: JavaChoice)

@Tag(Choice.`when`)
class Escaped

@Tag(Choice.PLAIN)
class Plain

@JavaTag(JavaChoice.`in`)
class Java

// FILE: JavaChoice.java
public enum JavaChoice {
    in
}
