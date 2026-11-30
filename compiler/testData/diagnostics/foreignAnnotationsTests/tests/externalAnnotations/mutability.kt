// FILE: J.java
import java.util.*;

public class J {
    public static List<String> foo() { return null; }
}

// FILE: usage.kt
fun test(): MutableList<String> {
    return <!RETURN_TYPE_MISMATCH!>J.foo()<!>
}

// FILE: annotations.xml
<root>
    <item name='J java.util.List&lt;java.lang.String&gt; foo()'>
        <annotation name='org.jetbrains.annotations.Unmodifiable'/>
    </item>
</root>
