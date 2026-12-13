@Target(AnnotationTarget.TYPE)
annotation class A

interface I
interface J

class Box<T>(t: T)

fun test(x: @A I) {
    if (x is J) {
        <expr>Box(x)</expr>
    }
}
