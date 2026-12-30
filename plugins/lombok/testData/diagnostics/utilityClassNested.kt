// RUN_PIPELINE_TILL: FRONTEND
// ISSUE: KT-91123
// FILE: NestedUtilityClassExample.java

import lombok.experimental.UtilityClass;

public class NestedUtilityClassExample {
    @UtilityClass
    public class NestedUtilityClass {
        public class NestedClass {
            int innerField = 1;
            static int staticField = 1;
            public void innerMethod() {}

            public class DoubleNestedClass {
                int innerField = 1;
                static int staticField = 1;
                public void innerMethod() {}
            }
        }

        int defaultField = 1;
        public void defaultMethod() {}
    }
}

// FILE: main.kt

fun foo() {
    // NestedUtilityClass becomes static, and it cannot be instantiated, should have INVISIBLE_REFERENCE
    NestedUtilityClassExample.<!INVISIBLE_REFERENCE!>NestedUtilityClass<!>()

    // NestedClass becomes static, should be allowed
    NestedUtilityClassExample.NestedUtilityClass.NestedClass()
    // DoubleNestedClass stays an inner class of NestedClass (KT-93260), should not be allowed
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.<!INNER_CLASS_CONSTRUCTOR_NO_RECEIVER!>DoubleNestedClass<!>()
    NestedUtilityClassExample.NestedUtilityClass.NestedClass().DoubleNestedClass()

    // innerField and innerMethod do not become static, should not be allowed
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.<!UNRESOLVED_REFERENCE!>innerField<!> = 2
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.<!UNRESOLVED_REFERENCE!>innerMethod<!>()
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.DoubleNestedClass.<!UNRESOLVED_REFERENCE!>innerField<!> = 2
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.DoubleNestedClass.<!UNRESOLVED_REFERENCE!>innerMethod<!>()

    // staticField is static, should be allowed
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.staticField = 2
    NestedUtilityClassExample.NestedUtilityClass.NestedClass.DoubleNestedClass.staticField = 2

    // NestedUtilityClass's fields and methods become static, should be allowed
    NestedUtilityClassExample.NestedUtilityClass.defaultField
    NestedUtilityClassExample.NestedUtilityClass.defaultMethod()

    // NestedUtilityClass cannot be instantiated, should have INVISIBLE_REFERENCE
    // NestedUtilityClass becomes final, should have FINAL_SUPERTYPE
    class SubclassNestedUtilityClass : <!FINAL_SUPERTYPE, INVISIBLE_REFERENCE!>NestedUtilityClassExample.NestedUtilityClass<!>()

    // NestedUtilityClassExample does not become final, should be allowed
    class SubclassNestedUtilityClassExample : NestedUtilityClassExample()

    // NestedClass does not become final, should be allowed
    class SubclassNestedClass : NestedUtilityClassExample.NestedUtilityClass.NestedClass()
}

/* GENERATED_FIR_TAGS: assignment, classDeclaration, functionDeclaration, integerLiteral, javaFunction, javaProperty,
javaType, localClass */
