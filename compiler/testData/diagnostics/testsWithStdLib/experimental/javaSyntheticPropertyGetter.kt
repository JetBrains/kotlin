// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-92805
// LANGUAGE_FEATURE_TOGGLED: ReportMissingDiagnosticsOnJavaDeclarations
// LANGUAGE: +ReferencesToSyntheticJavaProperties

// FILE: markers.kt
@RequiresOptIn
annotation class E

@RequiresOptIn(level = RequiresOptIn.Level.WARNING)
annotation class W

@E
class ExperimentalClass

interface WithProperty {
    val overridden: Int
}

// FILE: J.java
public class J<T> implements WithProperty {
    @E
    public int getFoo() { return 0; }
    public void setFoo(int value) {}

    @E
    public boolean isFlag() { return false; }

    @W
    public int getWarning() { return 0; }

    public int getMarkedSetter() { return 0; }
    @E
    public void setMarkedSetter(int value) {}

    @E
    public int getMarkedBoth() { return 0; }
    @E
    public void setMarkedBoth(int value) {}

    @E
    public T getGeneric() { return null; }

    @E
    @org.jetbrains.annotations.NotNull
    public ExperimentalClass getMarkedWithMarkedType() { return new ExperimentalClass(); }

    @E
    @Override
    public int getOverridden() { return 0; }

    @E
    public boolean getPrefixedBoolean() { return false; }

    @E
    public String getURL() { return ""; }

    public int getUnmarked() { return 0; }
}

// FILE: JavaInterface.java
public interface JavaInterface {
    @E
    int getFoo();
}

// FILE: UnmarkedOverride.java
public class UnmarkedOverride extends J<String> {
    @Override
    public int getFoo() { return 1; }
}

// FILE: NonGeneric.java
public class NonGeneric implements WithProperty {
    @E
    @Override
    public int getOverridden() { return 0; }
}

// FILE: JavaAnnotation.java
public @interface JavaAnnotation {
    @E
    int marked();
}

// FILE: test.kt
fun methodCalls(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>getFoo<!>()
    j.<!OPT_IN_USAGE_ERROR!>isFlag<!>()
    j.<!OPT_IN_USAGE!>getWarning<!>()
    j.<!OPT_IN_USAGE_ERROR!>setMarkedSetter<!>(1)
}

fun reads(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>foo<!>
    j.<!OPT_IN_USAGE_ERROR!>isFlag<!>
    j.<!OPT_IN_USAGE!>warning<!>
    j.markedSetter
    j.<!OPT_IN_USAGE_ERROR!>markedBoth<!>
    j.<!OPT_IN_USAGE_ERROR!>generic<!>
    j.<!OPT_IN_USAGE_ERROR!>markedWithMarkedType<!>
    j.<!OPT_IN_USAGE_ERROR!>overridden<!>
    j.unmarked
}

fun otherReads(j: J<String>, nullable: J<String>?) {
    nullable?.<!OPT_IN_USAGE_ERROR!>foo<!>
    with(j) { <!OPT_IN_USAGE_ERROR!>foo<!> }
    (j as WithProperty).overridden
}

fun overriddenAndAnnotation(n: NonGeneric, a: JavaAnnotation) {
    n.<!OPT_IN_USAGE_ERROR!>overridden<!>
    a.<!OPT_IN_USAGE_ERROR!>marked<!>
}

fun nameConversion(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>prefixedBoolean<!>
    j.<!OPT_IN_USAGE_ERROR!>url<!>
}

fun inheritance(i: JavaInterface, derived: Derived, unmarkedOverride: UnmarkedOverride) {
    i.<!OPT_IN_USAGE_ERROR!>foo<!>
    derived.<!OPT_IN_USAGE_ERROR!>foo<!>
    unmarkedOverride.foo
    unmarkedOverride.getFoo()
}

fun callableReferences(j: J<String>) {
    j::<!OPT_IN_USAGE_ERROR!>getFoo<!>
    j::<!OPT_IN_USAGE_ERROR!>foo<!>
    j::unmarked
}

fun writes(j: J<String>) {
    j.foo = 1
    j.<!OPT_IN_USAGE_ERROR!>markedSetter<!> = 1
    j.<!OPT_IN_USAGE_ERROR!>markedBoth<!> = 1
}

fun readsAndWrites(j: J<String>) {
    j.<!OPT_IN_USAGE_ERROR!>foo<!> += 1
    j.<!OPT_IN_USAGE_ERROR!>foo<!>++
    j.<!OPT_IN_USAGE_ERROR!>markedSetter<!> += 1
    j.<!OPT_IN_USAGE_ERROR, OPT_IN_USAGE_ERROR!>markedBoth<!> += 1
}

class Derived : J<String>() {
    fun test() {
        <!OPT_IN_USAGE_ERROR!>foo<!>
        super.<!OPT_IN_USAGE_ERROR!>foo<!>
    }
}

@OptIn(E::class, W::class)
fun optedIn(j: J<String>) {
    j.foo
    j.isFlag
    j.warning
}

@E
fun propagated(j: J<String>) {
    j.foo
}

/* GENERATED_FIR_TAGS: additiveExpression, annotationDeclaration, asExpression, assignment, classDeclaration,
classReference, flexibleType, functionDeclaration, incrementDecrementExpression, integerLiteral, interfaceDeclaration,
javaProperty, javaType, lambdaLiteral, localProperty, nullableType, propertyDeclaration, safeCall, superExpression */
