// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTIC_ARGUMENTS
// ISSUE: KT-88875, KT-93029
// WITH_STDLIB
// FULL_JDK
// MODULE: m1
const val REPLACEMENT = "bar()"

@Deprecated("Use 'bar' instead", ReplaceWith("bar()"))
fun withExpression() {}

@Deprecated("Use 'bar' instead.", ReplaceWith("Bar" + "()", "pkg.Bar"))
fun withSingleImport() {}

@Deprecated("Use 'bar' instead", ReplaceWith(expression = "Bar(Baz())", imports = ["pkg.Bar", "pkg.Baz"]))
fun withMultipleImports() {}

@Deprecated("Use 'bar' instead", ReplaceWith(imports = arrayOf("pkg.Bar"), expression = "Bar()"))
fun withArrayOfImports() {}

@Deprecated("Use 'bar' instead", ReplaceWith("Bar()", *["pkg.Bar"]))
fun withSpreadImports() {}

@Deprecated("Use 'bar' instead", ReplaceWith(REPLACEMENT))
fun withConstExpression() {}

fun test0() {
    <!DEPRECATION("fun withExpression(): Unit;  Use 'bar' instead. Replace with 'bar()'.")!>withExpression<!>()
    <!DEPRECATION("fun withSingleImport(): Unit;  Use 'bar' instead. Replace with 'Bar()' and import 'pkg.Bar'.")!>withSingleImport<!>()
    <!DEPRECATION("fun withMultipleImports(): Unit;  Use 'bar' instead. Replace with 'Bar(Baz())' and import 'pkg.Bar', 'pkg.Baz'.")!>withMultipleImports<!>()
    <!DEPRECATION("fun withArrayOfImports(): Unit;  Use 'bar' instead. Replace with 'Bar()' and import 'pkg.Bar'.")!>withArrayOfImports<!>()
    <!DEPRECATION("fun withSpreadImports(): Unit;  Use 'bar' instead. Replace with 'Bar()' and import 'pkg.Bar'.")!>withSpreadImports<!>()
    <!DEPRECATION("fun withConstExpression(): Unit;  Use 'bar' instead. Replace with 'bar()'.")!>withConstExpression<!>()
}

// MODULE: m2(m1)
@Deprecated("", ReplaceWith("bar" + "()"))
fun withEmptyMessage() {}

@Deprecated("Use 'bar' instead", ReplaceWith(""))
fun withEmptyExpression() {}

@Deprecated("Use 'bar' instead", level = DeprecationLevel.ERROR, replaceWith = ReplaceWith("bar()"))
fun withError() {}

@Deprecated("Use 'newProp' instead", ReplaceWith("newProp"))
val oldProp = 1

@Deprecated("Use 'New' instead", ReplaceWith("New"))
class Old

typealias OldAlias = <!DEPRECATION("class Old : Any;  Use 'New' instead. Replace with 'New'.")!>Old<!>

fun bar() {}

fun test() {
    <!DEPRECATION("fun withExpression(): Unit;  Use 'bar' instead. Replace with 'bar()'.")!>withExpression<!>()
    <!DEPRECATION("fun withSingleImport(): Unit;  Use 'bar' instead. Replace with 'Bar()' and import 'pkg.Bar'.")!>withSingleImport<!>()
    <!DEPRECATION("fun withMultipleImports(): Unit;  Use 'bar' instead. Replace with 'Bar(Baz())' and import 'pkg.Bar', 'pkg.Baz'.")!>withMultipleImports<!>()
    <!DEPRECATION("fun withArrayOfImports(): Unit;  Use 'bar' instead. Replace with 'Bar()' and import 'pkg.Bar'.")!>withArrayOfImports<!>()
    <!DEPRECATION("fun withSpreadImports(): Unit;  Use 'bar' instead. Replace with 'Bar()' and import 'pkg.Bar'.")!>withSpreadImports<!>()
    <!DEPRECATION("fun withConstExpression(): Unit;  Use 'bar' instead. Replace with 'bar()'.")!>withConstExpression<!>()
    <!DEPRECATION("fun withEmptyMessage(): Unit;  Replace with 'bar()'.")!>withEmptyMessage<!>()
    <!DEPRECATION("fun withEmptyExpression(): Unit;  Use 'bar' instead. Replace with ''.")!>withEmptyExpression<!>()
    <!DEPRECATION_ERROR("fun withError(): Unit;  Use 'bar' instead. Replace with 'bar()'.")!>withError<!>()
    <!DEPRECATION("val oldProp: Int;  Use 'newProp' instead. Replace with 'newProp'.")!>oldProp<!>
    val x: <!DEPRECATION("class Old : Any;  Use 'New' instead. Replace with 'New'.")!>Old<!>? = null
    val y: <!TYPEALIAS_EXPANSION_DEPRECATION("typealias OldAlias = Old; typealias OldAlias = Old; Use 'New' instead")!>OldAlias<!>? = null

    // From a library
    "".<!DEPRECATION_ERROR("fun String.toUpperCase(): String;  Use uppercase() instead. Replace with 'uppercase(Locale.getDefault())' and import 'java.util.Locale'.")!>toUpperCase<!>()
}

/* GENERATED_FIR_TAGS: classDeclaration, collectionLiteral, const, functionDeclaration, integerLiteral, localProperty,
nullableType, propertyDeclaration, stringLiteral, typeAliasDeclaration */
