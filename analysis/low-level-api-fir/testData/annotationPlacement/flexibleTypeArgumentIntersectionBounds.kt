@Target(AnnotationTarget.TYPE)
annotation class A

@Target(AnnotationTarget.TYPE)
annotation class B

interface I
interface J

class Box<T>(t: T)

fun test(x: @A I, y: I?) {
    if (x is J && y is @B J?) {
        <expr>Box(x)</expr>
        <expr_upper>Box(y)</expr_upper>
    }
}
