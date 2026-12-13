@Target(AnnotationTarget.TYPE)
annotation class A

interface J

class Box<T>(t: T)

fun test(x: List<@A String>) {
    if (x is J) {
        <expr>Box(x)</expr>
    }
}
