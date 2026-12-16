// JDK_KIND: FULL_JDK_17
// WITH_STDLIB
// ISSUE: KT-92810
// LANGUAGE: +ReportMissingDiagnosticsOnJavaDeclarations

// FILE: E.java
@kotlin.RequiresOptIn
public @interface E {}

// FILE: MethodMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.METHOD)
public @interface MethodMarker {}

// FILE: FieldMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.FIELD)
public @interface FieldMarker {}

// FILE: ComponentMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.RECORD_COMPONENT)
public @interface ComponentMarker {}

// FILE: ParameterMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.PARAMETER)
public @interface ParameterMarker {}

// FILE: HasX.java
public interface HasX {
    int x();
}

// FILE: R.java
public record R(@E int x, int unmarked) implements HasX {
    public int x(int overload) { return overload; }
}

// FILE: Generic.java
public record Generic<T>(@E T x) {}

// FILE: Vararg.java
public record Vararg(@E int... x) {}

// FILE: CompactConstructor.java
public record CompactConstructor(@E int x) {
    public CompactConstructor {}
}

// FILE: ExplicitAccessor.java
public record ExplicitAccessor(@E int x) {
    public int x() { return x; }
}

// FILE: MarkedExplicitAccessor.java
public record MarkedExplicitAccessor(@E int x) {
    @E
    public int x() { return x; }
}

// FILE: Targets.java
public record Targets(
    @MethodMarker int method,
    @FieldMarker int field,
    @ComponentMarker int component,
    @ParameterMarker int parameter
) {}

// FILE: test.kt
fun test(r: R, hasX: HasX) {
    r.<!OPT_IN_USAGE_ERROR!>x<!>()
    r.<!OPT_IN_USAGE_ERROR!>x<!>
    r.x(1)
    r.unmarked()
    hasX.x()
    R(1, 2)
}

fun recordShapes(generic: Generic<String>, vararg: Vararg, compactConstructor: CompactConstructor) {
    generic.<!OPT_IN_USAGE_ERROR!>x<!>()
    generic.<!OPT_IN_USAGE_ERROR!>x<!>
    vararg.<!OPT_IN_USAGE_ERROR!>x<!>()
    compactConstructor.<!OPT_IN_USAGE_ERROR!>x<!>()
}

fun explicitAccessors(explicit: ExplicitAccessor, marked: MarkedExplicitAccessor) {
    explicit.x()
    explicit.x
    marked.<!OPT_IN_USAGE_ERROR!>x<!>()
    marked.<!OPT_IN_USAGE_ERROR!>x<!>
}

fun targets(t: Targets) {
    t.<!OPT_IN_USAGE_ERROR!>method<!>()
    t.field()
    t.component()
    t.parameter()
}

@OptIn(E::class)
fun optedIn(r: R) {
    r.x()
    r.x
}
