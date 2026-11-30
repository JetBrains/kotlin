// MODULE: main
// FILE: module-info.java
@Deprecated
module annotated.elements {
    exports sample;
}

// FILE: sample/package-info.java
/** An annotated package. */
@Deprecated
@PackageLabel("sample package")
package sample;

// FILE: sample/PackageLabel.java
package sample;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;

@Documented
@Target(ElementType.PACKAGE)
public @interface PackageLabel {
    String value();
}

// FILE: sample/Declarations.kt
package sample

@MustBeDocumented
annotation class Label(val text: String, val number: Int = 42)

@Label("class")
class Annotated @Label("constructor") constructor() {
    constructor(@Label("constructor parameter") value: String) : this()
    @Label("function", 7)
    fun annotated() {}
    fun annotatedParameters(@Label("first") first: String, second: Int, @Label("third", 3) third: Boolean) {}
    @Label("property")
    val property: String = ""
    @get:Label("getter")
    @set:Label("setter")
    var accessors: String = ""
    fun plain() {}
}
@Label("alias")
typealias AnnotatedAlias = String

@Target(AnnotationTarget.TYPE_PARAMETER)
@MustBeDocumented
annotation class TypeParameterLabel(val text: String)

class AnnotatedTypeParameters<@TypeParameterLabel("class") T, U>
@Label("function")
fun <@TypeParameterLabel("function") T, U> annotatedTypeParameters(value: T, other: U) {}
typealias AnnotatedAliasTypeParameters<@TypeParameterLabel("alias") T> = List<T>
fun @receiver:Label("function receiver") String.annotatedReceiver() {}
val @receiver:Label("property receiver") String.annotatedPropertyReceiver: Int get() = 0
context(@Label("function context") label: String, plain: Int)
fun annotatedContext() {}
context(@Label("property context") label: String)
val annotatedPropertyContext: Int get() = 0
enum class AnnotatedEnum {
    @Label("entry")
    ANNOTATED,
    PLAIN,
}
fun plain() {}

// FILE: sample/AnnotatedJava.java
package sample;
@Deprecated
public class AnnotatedJava {
    @Deprecated
    public void annotated() {}
    public void annotatedParameters(@Deprecated String first, int second) {}
    public void plain() {}

    private String title;
    @Deprecated
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
}
