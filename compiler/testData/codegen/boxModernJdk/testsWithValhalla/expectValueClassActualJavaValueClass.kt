// VALHALLA_VALUE_CLASSES
// LANGUAGE: +FullValueClasses +MultiPlatformProjects
// ISSUE: KT-91360

// MODULE: common
// FILE: common.kt
expect value class Point(x: Int) {
    fun getX(): Int
}

fun commonX(): Int = Point(42).getX()

// MODULE: jvm()()(common)
// FILE: JavaPoint.java
public value class JavaPoint {
    private final int x;

    public JavaPoint(int x) {
        this.x = x;
    }

    public int getX() {
        return x;
    }
}

// FILE: jvm.kt
actual typealias Point = JavaPoint

fun box(): String {
    val x = commonX()
    return if (x == 42) "OK" else "Fail: $x"
}
