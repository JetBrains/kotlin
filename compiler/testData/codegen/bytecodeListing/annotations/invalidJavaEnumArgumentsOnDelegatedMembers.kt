// TARGET_BACKEND: JVM
// WITH_STDLIB
// ISSUE: KT-90361
// ISSUE: KT-90363
// DISABLE_JAVA_FACADE

// FILE: neg/Marker.kt
package neg

@Retention(AnnotationRetention.RUNTIME)
annotation class Marker(val value: Scope) {
    enum class Scope { A, B }
    class Inner {
        companion object {
            const val CONST: Int = 1
        }
    }
    object Holder {
        val VALUE: Scope = Scope.A
    }
}

@Retention(AnnotationRetention.RUNTIME)
annotation class ArrayMarker(vararg val value: Marker.Scope)

// FILE: neg/RequiredJavaAnnotation.java
package neg;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiredJavaAnnotation {
    int value();
}

// FILE: neg/DefaultedJavaAnnotation.java
package neg;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
@Retention(RetentionPolicy.RUNTIME)
public @interface DefaultedJavaAnnotation {
    int value() default 7;
}

// FILE: neg/RequiredJavaArrayAnnotation.java
package neg;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiredJavaArrayAnnotation {
    int[] value();
}

// FILE: neg/NestingJavaAnnotation.java
package neg;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
@Retention(RetentionPolicy.RUNTIME)
public @interface NestingJavaAnnotation {
    RequiredJavaAnnotation value();
}

// FILE: neg/Greeter.java
package neg;

import neg.Marker.Scope;

public interface Greeter {
    @ArrayMarker({Scope.A, Scope.MISSING})
    String arrayWithMissingEntry();

    // A Kotlin vararg may be omitted, so this annotation is kept with an empty array.
    @ArrayMarker
    String arrayWithoutValue();

    @Marker(Scope.MISSING)
    String missingEntry();

    @Marker(Missing.VALUE)
    String missingQualifier();

    @Marker(com.missing.Scope.VALUE)
    String missingPackage();

    @Marker(Marker.Inner.CONST)
    String nonEnumNestedField();

    @Marker(Marker.Holder.VALUE)
    String objectProperty();

    @DefaultedJavaAnnotation
    String javaAnnotationWithDefault();

    // The required value is missing, so this annotation is dropped from the delegated member.
    @RequiredJavaAnnotation
    String javaAnnotationWithoutDefault();

    @RequiredJavaArrayAnnotation
    String javaArrayAnnotationWithoutValue();

    @RequiredJavaArrayAnnotation({})
    String javaArrayAnnotationWithEmptyValue();

    @NestingJavaAnnotation(@RequiredJavaAnnotation)
    String javaNestedAnnotationWithoutRequiredValue();
}

// FILE: neg/main.kt
package neg

class GreeterImpl : Greeter {
    override fun arrayWithMissingEntry(): String = "arrayWithMissingEntry"
    override fun arrayWithoutValue(): String = "arrayWithoutValue"
    override fun missingEntry(): String = "missingEntry"
    override fun missingQualifier(): String = "missingQualifier"
    override fun missingPackage(): String = "missingPackage"
    override fun nonEnumNestedField(): String = "nonEnumNestedField"
    override fun objectProperty(): String = "objectProperty"
    override fun javaAnnotationWithDefault(): String = "javaAnnotationWithDefault"
    override fun javaAnnotationWithoutDefault(): String = "javaAnnotationWithoutDefault"
    override fun javaArrayAnnotationWithoutValue(): String = "javaArrayAnnotationWithoutValue"
    override fun javaArrayAnnotationWithEmptyValue(): String = "javaArrayAnnotationWithEmptyValue"
    override fun javaNestedAnnotationWithoutRequiredValue(): String = "javaNestedAnnotationWithoutRequiredValue"
}

class Delegator(delegate: Greeter) : Greeter by delegate
