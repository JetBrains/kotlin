// WITH_STDLIB
// ISSUE: KT-92809
// LANGUAGE: +ReportMissingDiagnosticsOnJavaDeclarations

// FILE: E.java
@kotlin.RequiresOptIn
public @interface E {}

// FILE: Marked.java
@E
public class Marked {}

// FILE: J.java
import org.jetbrains.annotations.NotNull;

public class J {
    public Marked getFlexible() { return null; }
    @NotNull
    public Marked getNotNull() { return new Marked(); }

    public Marked field;

    public java.util.List<Marked> list() { return null; }
    public Marked[] array() { return null; }
    public RawBox raw() { return null; }

    public void parameter(Marked parameter) {}
    public void varargs(Marked... parameters) {}

    public String unmarked() { return null; }

    public static class RawBox<T extends Marked> {}
}

// FILE: test.kt
fun test(j: J) {
    j.<!OPT_IN_USAGE_ERROR!>getFlexible<!>()
    j.<!OPT_IN_USAGE_ERROR!>flexible<!>
    j.<!OPT_IN_USAGE_ERROR!>getNotNull<!>()
    j.<!OPT_IN_USAGE_ERROR!>notNull<!>
    j.<!OPT_IN_USAGE_ERROR!>field<!>
    j.<!OPT_IN_USAGE_ERROR!>list<!>()
    j.<!OPT_IN_USAGE_ERROR!>array<!>()
    j.raw()
    j.<!OPT_IN_USAGE_ERROR!>parameter<!>(null)
    j.<!OPT_IN_USAGE_ERROR!>varargs<!>()
    j.unmarked()
}

@OptIn(E::class)
fun optedIn(j: J) {
    j.getFlexible()
    j.flexible
    j.getNotNull()
    j.notNull
    j.field
    j.list()
    j.array()
    j.raw()
    j.parameter(null)
    j.varargs()
    j.unmarked()
}
