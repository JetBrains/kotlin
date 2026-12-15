// ISSUE: KT-92737
// RUN_PIPELINE_TILL: FRONTEND

// FILE: A1.java
import lombok.SuperBuilder;
@SuperBuilder public class A1 {}

// FILE: A2.java
import lombok.SuperBuilder;
@SuperBuilder public final class A2 { private String a; }

// FILE: Outer3.java
import lombok.SuperBuilder;
public class Outer3 { @SuperBuilder public static class A3 { private String a; } }

// FILE: G4.java
import lombok.SuperBuilder;
@SuperBuilder public class G4<T> { private T v; }

// FILE: P5.java
import lombok.SuperBuilder;
@SuperBuilder public abstract class P5 { private String p; }

// FILE: L5.java
import lombok.SuperBuilder;
@SuperBuilder public class L5 extends P5 { private String l; }

// FILE: P6.java
import lombok.SuperBuilder;
@SuperBuilder public class P6 { private String p; }

// FILE: L6.java
import lombok.SuperBuilder;
@SuperBuilder public class L6 extends P6 { private String l; }

// FILE: S7.java
import lombok.SuperBuilder;
@SuperBuilder public sealed class S7 permits F7 { private String a; }

// FILE: F7.java
import lombok.SuperBuilder;
@SuperBuilder public final class F7 extends S7 {}

// FILE: P8.java
import lombok.SuperBuilder;
@SuperBuilder public class P8 { private String p; }

// FILE: L8.java
import lombok.SuperBuilder;
@SuperBuilder public class L8 extends P8 { private String l; }


// FILE: test.kt

fun test() {
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>A1.A1Builder<A1, Nothing>()<!>                    // ERR, no fields
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>A2.A2Builder<A2, Nothing>()<!>                    // ERR, final class
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>Outer3.A3.A3Builder<Outer3.A3, Nothing>()<!>      // ERR, nested static class
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>G4.G4Builder<String, G4<String>, Nothing>()<!>    // ERR, generic class

    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>L5.L5Builder<L5, Nothing>()<!>                    // ERR, child of an abstract parent
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>P6.P6Builder<P6, Nothing>()<!>                    // ERR, open parent of a @SuperBuilder child
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>L6.L6Builder<L6, Nothing>()<!>                    // ERR
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>F7.F7Builder<F7, Nothing>()<!>                    // ERR, final subclass of a sealed class
    <!CREATING_AN_INSTANCE_OF_ABSTRACT_CLASS!>L8.L8Builder<L8, Nothing>()<!>                    // ERR, P8 from a compiled jar, L8 from source
}

/* GENERATED_FIR_TAGS: capturedType, classDeclaration, functionDeclaration, javaFunction, javaType, override,
starProjection, stringLiteral, thisExpression */
