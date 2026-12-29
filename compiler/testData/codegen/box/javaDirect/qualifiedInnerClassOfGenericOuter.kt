// TARGET_BACKEND: JVM
// ISSUE: KT-93471
// FILE: p/Node.java
package p;

public class Node<K, V> {
    public class Table {
        public class Entry {
            public V value;
        }
    }

    public Table.Entry entry;

    public void init(V value) {
        entry = new Table().new Entry();
        entry.value = value;
    }
}

// FILE: p/StringNode.java
package p;

public class StringNode extends Node<Integer, String> {
    public Table.Entry inheritedEntry() {
        return entry;
    }
}

// FILE: test.kt
import p.*

fun length(node: Node<Int, String>): Int = node.entry.value.length

fun box(): String {
    val node = StringNode()
    node.init("OK")
    if (length(node) != 2) return "FAIL"
    val result: String = node.inheritedEntry().value
    return result
}
