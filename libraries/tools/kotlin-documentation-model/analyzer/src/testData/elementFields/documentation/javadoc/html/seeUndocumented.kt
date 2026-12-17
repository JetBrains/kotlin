// MODULE: main
// FILE: sample/Source.java
package sample;

public interface Source {
    String getProperty(String k, String v);

    /**
     * @see #getProperty(String, String)
     */
    String getProperty(String k);
}
