@Target(AnnotationTarget.TYPE)
annotation class A

interface I
interface J

class Box<T>(t: T)

fun test(x: I) {
    if (x is @A J) {
        <expr>Box(x)</expr>
    }
}
