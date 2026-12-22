// RUN_PIPELINE_TILL: FRONTEND
// FULL_JDK
// FILE: J40.java
import lombok.Builder;

public enum J40 {
    A;

    <!ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS!>@Builder<!>
    J40() {}
}

// FILE: J41.java
import lombok.Builder;

public class J41 {
    @Builder
    public J41() {}
}

// FILE: test.kt
fun testJavaBuilders() {
    J40.<!UNRESOLVED_REFERENCE!>builder<!>().build()
    J41.builder().build()
}