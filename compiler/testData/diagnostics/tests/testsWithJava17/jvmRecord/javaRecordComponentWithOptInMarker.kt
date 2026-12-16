// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB
// ISSUE: KT-92810
// LANGUAGE: +ReferencesToSyntheticJavaProperties, +ReportMissingDiagnosticsOnJavaDeclarations

// FILE: markers.kt
@RequiresOptIn
annotation class E

@RequiresOptIn(level = RequiresOptIn.Level.WARNING)
annotation class W

@RequiresOptIn
@Target(AnnotationTarget.FUNCTION)
annotation class FunctionMarker

@RequiresOptIn
@Target(AnnotationTarget.PROPERTY_GETTER)
annotation class GetterMarker

@RequiresOptIn
@Target(AnnotationTarget.FIELD)
annotation class FieldMarker

// FILE: JavaMarker.java
@kotlin.RequiresOptIn
public @interface JavaMarker {}

// FILE: JavaMethodMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.METHOD)
public @interface JavaMethodMarker {}

// FILE: JavaComponentMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.RECORD_COMPONENT)
public @interface JavaComponentMarker {}

// FILE: JavaParameterMarker.java
import java.lang.annotation.*;

@kotlin.RequiresOptIn
@Target(ElementType.PARAMETER)
public @interface JavaParameterMarker {}

// FILE: HasX.java
public interface HasX {
    int x();
}

// FILE: R.java
public record R(@E int x, @W int warning, int unmarked) implements HasX {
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

// FILE: Outer.java
public class Outer {
    public record Nested(@E int x) {}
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
    @JavaMarker int javaMarker,
    @FunctionMarker int functionMarker,
    @GetterMarker int getterMarker,
    @JavaMethodMarker int javaMethodMarker,
    @FieldMarker int fieldMarker,
    @JavaComponentMarker int javaComponentMarker,
    @JavaParameterMarker int javaParameterMarker
) {}

// FILE: OtherAnnotations.java
import org.jetbrains.annotations.*;

public record OtherAnnotations(@Deprecated int deprecated, @Nullable String nullable) {}

// FILE: test.kt
fun methodCalls(r: R, nullable: R?, hasX: HasX) {
    r.x()
    r.x(1)
    r.warning()
    r.unmarked()
    nullable?.x()
    with(r) { x() }
    hasX.x()
}

fun properties(r: R) {
    r.x
    r.warning
    r.unmarked
}

fun callableReferences(r: R) {
    Outer.Nested::x
    r::warning
}

fun constructors() {
    R(1, 2, 3)
    CompactConstructor(1)
}

fun recordShapes(
    generic: Generic<String>,
    vararg: Vararg,
    compactConstructor: CompactConstructor,
    nested: Outer.Nested,
) {
    generic.x()
    generic.x
    vararg.x()
    compactConstructor.x()
    nested.x()
}

fun explicitAccessors(explicit: ExplicitAccessor, marked: MarkedExplicitAccessor) {
    explicit.x()
    explicit.x
    marked.<!OPT_IN_USAGE_ERROR!>x<!>()
    marked.<!OPT_IN_USAGE_ERROR!>x<!>
}

fun targets(t: Targets) {
    t.javaMarker()
    t.functionMarker()
    t.getterMarker()
    t.javaMethodMarker()
    t.fieldMarker()
    t.javaComponentMarker()
    t.javaParameterMarker()
}

fun otherAnnotations(o: OtherAnnotations) {
    o.deprecated()
    o.nullable().length
}

@OptIn(E::class)
fun optedIn(r: R) {
    r.x()
    r.x
}

@E
fun propagated(r: R) {
    r.x()
}

/* GENERATED_FIR_TAGS: annotationDeclaration, classReference, flexibleType, functionDeclaration, integerLiteral,
javaCallableReference, javaFunction, javaProperty, javaType, lambdaLiteral, nullableType, safeCall */
