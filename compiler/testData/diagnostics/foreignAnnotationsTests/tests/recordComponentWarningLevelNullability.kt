// JDK_KIND: FULL_JDK_17
// ISSUE: KT-92815
// RENDER_DIAGNOSTICS_FULL_TEXT

// FILE: R.java
public record R(@org.jetbrains.annotations.Nullable String strict, @androidx.annotation.RecentlyNullable String warning) {}

// FILE: main.kt
fun test(r: R) {
    r.strict().length
    r.warning().length
}
