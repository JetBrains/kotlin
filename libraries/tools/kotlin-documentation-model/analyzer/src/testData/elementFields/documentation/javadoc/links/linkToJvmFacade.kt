// MODULE: main
// FILE: sample/Utils.kt
package sample

fun topLevelFun(x: Int): Int = x

val topLevelProperty: String = ""

// FILE: sample/Foo.java
package sample;

// TODO KT-93044: links to members of the JVM facade class resolve to the package instead of the member
public class Foo {
    /**
     * {@link UtilsKt#topLevelFun(int)}
     * {@link UtilsKt#getTopLevelProperty()}
     * @see UtilsKt
     */
    public void foo() {
    }
}
