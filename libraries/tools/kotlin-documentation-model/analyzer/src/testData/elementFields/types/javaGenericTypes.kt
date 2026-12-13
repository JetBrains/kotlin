// VISIBILITIES: PUBLIC, PROTECTED, PACKAGE_PROTECTED, PACKAGE_PRIVATE, PRIVATE
// MODULE: main
// FILE: example/JavaTypes.java
package example;

import java.util.List;
import java.util.Map;

interface Base<T> {}

public class JavaTypes<T extends CharSequence & Comparable<T>> implements Base<List<T>> {
    public T typeParameter;
    public List<String> parameterized;
    public Map<String, List<T>> nested;

    public JavaTypes() {}

    public <U extends Number> JavaTypes(T value, U own) {}

    public <R extends Number & Comparable<R>> R convert(R input) {
        return input;
    }
}
