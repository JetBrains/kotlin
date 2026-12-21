// MODULE: main
// FILE: sample/StringList.java
package sample;
import java.util.LinkedList;

public class StringList extends LinkedList<String> {
    /**
     * no class: {@link #getFirst() a}
     * with class: {@link StringList#getFirst() b}
     * parent: {@link LinkedList#getFirst() c}
     */
    @Override
    public String getFirst() {
        return super.getFirst();
    }
}
