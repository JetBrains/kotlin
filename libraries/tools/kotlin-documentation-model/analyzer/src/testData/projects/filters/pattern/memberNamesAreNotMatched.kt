// MODULE: main
// INCLUDE: sample.KotlinBean.value, sample.JavaBean.value
// FILE: sample/KotlinBean.kt
package sample

class KotlinBean {
    val value: Int = 0
}

// FILE: sample/JavaBean.java
package sample;

public class JavaBean {
    private int value = 0;

    public int getValue() {
        return value;
    }

    public void setValue(int value) {
        this.value = value;
    }
}
