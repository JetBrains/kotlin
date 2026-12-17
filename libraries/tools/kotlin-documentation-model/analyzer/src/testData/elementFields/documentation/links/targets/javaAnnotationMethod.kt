// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * [Storage.value]
 */
val usage = 0

// FILE: sample/Storage.java
package sample;

@interface Storage {
    String value() default "";
}
