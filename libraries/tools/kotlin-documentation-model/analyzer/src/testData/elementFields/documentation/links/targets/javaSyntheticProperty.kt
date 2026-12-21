// MODULE: main
// FILE: sample/Test.kt
package sample

/**
 * setValue: [Storage.setValue]
 * prop: [Storage.prop] refers to a Java synthetic property, see KT-86394
 */
val usage = 0

// FILE: sample/Storage.java
package sample;

class Storage {
    void setValue(String value) {}
    String getProp() { return null; }
}
