// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92809
// LANGUAGE_FEATURE_TOGGLED: ReportMissingDiagnosticsOnJavaDeclarations
// LANGUAGE: +ReferencesToSyntheticJavaProperties

// FILE: markers.kt
@RequiresOptIn
annotation class E

@RequiresOptIn(level = RequiresOptIn.Level.WARNING)
annotation class W

@E
class Marked

@W
class MarkedWithWarning

class Outer {
    @E
    class NestedMarked
}

class Box<T>

class BoundedBox<T : CharSequence>

@E
class MarkedBox<T>

// FILE: J.java
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class J<T> {
    public J() {}
    public J(Marked parameter) {}

    public Marked getFlexible() { return null; }
    public void setFlexible(Marked value) {}

    @NotNull
    public Marked getNotNull() { return new Marked(); }
    @Nullable
    public Marked getNullable() { return null; }

    public MarkedWithWarning getWarning() { return null; }
    public Outer.NestedMarked getNested() { return null; }
    public T getGeneric() { return null; }

    @E
    public Marked getMarkedGetterWithMarkedType() { return null; }

    @NotNull
    public Box<Marked> getFlexibleArgument() { return new Box<Marked>(); }
    @NotNull
    public Marked flexibleAndNotNull(Marked parameter) { return new Marked(); }

    public Marked field;
    public static Marked staticField;

    public java.util.List<Marked> list() { return null; }
    public Marked[] array() { return null; }
    public Box<? extends Marked> wildcard() { return null; }
    public Box<?> star() { return null; }
    public RawBox raw() { return null; }
    public MarkedBox rawMarked() { return null; }

    public void parameter(Marked parameter) {}
    public void varargs(Marked... parameters) {}
    public void sam(Sam sam) {}

    public Box<String> unmarked() { return null; }

    public static class RawBox<T extends Marked> {}

    public interface Sam {
        void run(Marked parameter);
    }
}

// FILE: test.kt
fun <T> id(t: T): T = t

fun returnTypes(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>getFlexible<!>()
    j.<!OPT_IN_USAGE_ERROR!>getNotNull<!>()
    j.<!OPT_IN_USAGE_ERROR!>getNullable<!>()
    j.<!OPT_IN_USAGE!>getWarning<!>()
    j.<!OPT_IN_USAGE_ERROR!>getNested<!>()
    j.unmarked()
}

fun properties(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>flexible<!>
    j.<!OPT_IN_USAGE_ERROR!>flexible<!> = null
    j.<!OPT_IN_USAGE_ERROR!>notNull<!>
    j.<!OPT_IN_USAGE_ERROR!>nullable<!>
    j.<!OPT_IN_USAGE!>warning<!>
    j.<!OPT_IN_USAGE_ERROR!>nested<!>
    j.<!OPT_IN_USAGE_ERROR!>markedGetterWithMarkedType<!>
    j.<!OPT_IN_USAGE_ERROR!>field<!>
    j.<!OPT_IN_USAGE_ERROR!>field<!> = null
    J.<!OPT_IN_USAGE_ERROR!>staticField<!>
}

fun typeArguments(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>flexibleArgument<!>
    j.<!OPT_IN_USAGE_ERROR!>list<!>()
    j.<!OPT_IN_USAGE_ERROR!>array<!>()
    j.<!OPT_IN_USAGE_ERROR!>wildcard<!>()
    j.star()
    j.raw()
}

fun parameters(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>parameter<!>(null)
    j.<!OPT_IN_USAGE_ERROR!>varargs<!>()
    j.<!OPT_IN_USAGE_ERROR!>flexibleAndNotNull<!>(null)
    j.sam {}
    j.sam { <!OPT_IN_USAGE_ERROR!>it<!> }
    <!OPT_IN_USAGE_ERROR!>J<!><String>(null)
    J<String>()
}

fun substituted(j: <!OPT_IN_USAGE_ERROR!>J<<!OPT_IN_USAGE_ERROR!>Marked<!>><!>) {
    <!OPT_IN_USAGE_ERROR!>j<!>.<!OPT_IN_USAGE_ERROR!>getGeneric<!>()
    <!OPT_IN_USAGE_ERROR!>j<!>.<!OPT_IN_USAGE_ERROR!>generic<!>
}

fun inferred(j: J<String>) {
    val local = j.<!OPT_IN_USAGE_ERROR!>flexible<!>
    <!OPT_IN_USAGE_ERROR!>local<!>
    <!OPT_IN_USAGE_ERROR!>id<!>(j.<!OPT_IN_USAGE_ERROR!>flexible<!>)
}

fun callableReferences(j: J<String>) {
    j::<!OPT_IN_USAGE_ERROR!>getFlexible<!>
    j::<!OPT_IN_USAGE_ERROR!>flexible<!>
    j::<!OPT_IN_USAGE_ERROR!>parameter<!>
}

@OptIn(E::class, W::class)
fun optedIn(j: J<String>) {
    j.getFlexible()
    j.flexible
    j.warning
    j.parameter(null)
}

@E
fun propagated(j: J<String>) {
    j.flexible
}

fun rawTypeOfMarkedClass(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>rawMarked<!>()
}

/* GENERATED_FIR_TAGS: annotationDeclaration, assignment, callableReference, classDeclaration, classReference,
flexibleType, functionDeclaration, javaCallableReference, javaFunction, javaProperty, javaType, lambdaLiteral,
localProperty, nestedClass, nullableType, outProjection, propertyDeclaration, samConversion, starProjection,
typeConstraint, typeParameter */
