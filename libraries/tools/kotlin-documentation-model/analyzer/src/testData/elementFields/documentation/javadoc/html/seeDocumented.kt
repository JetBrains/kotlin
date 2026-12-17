// MODULE: main
// FILE: sample/Source.java
package sample;

public interface Source {
    String getProperty(String k, String v);

    /**
     * @see #getProperty(String, String) this is a reference to a method that is present on the same class.
     */
    String getProperty(String k);
}
