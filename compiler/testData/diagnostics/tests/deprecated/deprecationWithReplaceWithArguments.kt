// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTIC_ARGUMENTS
// ISSUE: KT-88875, KT-93029
// MODULE: m1
const val IMPORT = "pkg.Baz"

typealias RW = ReplaceWith

@Deprecated("m", ReplaceWith("Bar(Baz())", "pkg.Bar", "pkg.Baz"))
fun positionalImports() {}

@Deprecated("m", ReplaceWith("Bar()", *arrayOf("pkg.Bar")))
fun spreadArrayOfImports() {}

@Deprecated("m", ReplaceWith("Bar(Baz())", "pkg." + "Bar", IMPORT))
fun constantImports() {}

@Deprecated("m", ReplaceWith(expression = "Bar()", "pkg.Bar"))
fun namedThenPositionalImports() {}

@Deprecated("m", ReplaceWith("bar()", imports = []))
fun emptyImports() {}

@Deprecated("m", ReplaceWith("bar()", ""))
fun emptyImport() {}

@Deprecated("m", kotlin.ReplaceWith("Bar()", "pkg.Bar"))
fun qualifiedReplaceWith() {}

@Deprecated("m", RW("Bar()", "pkg.Bar"))
fun aliasedReplaceWith() {}

@Deprecated("", ReplaceWith("Bar()", imports = ["pkg.Bar"]))
fun emptyMessageWithImports() {}

@Deprecated("Use 'bar' instead!", ReplaceWith("Bar()", "pkg.Bar"))
fun messageWithExclamationMark() {}

@Deprecated("m", ReplaceWith("Bar()", "pkg.Bar"), DeprecationLevel.ERROR)
fun errorWithImports() {}

@Deprecated("m", ReplaceWith("f({0}, '{1}')", "p.{0}"))
fun formatPatternLike() {}

@Deprecated("m", ReplaceWith("{"))
fun unmatchedBrace() {}

fun test1() {
    <!DEPRECATION("fun positionalImports(): Unit;  m. Replace with 'Bar(Baz())' and import 'pkg.Bar', 'pkg.Baz'.")!>positionalImports<!>()
    <!DEPRECATION("fun spreadArrayOfImports(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>spreadArrayOfImports<!>()
    <!DEPRECATION("fun constantImports(): Unit;  m. Replace with 'Bar(Baz())' and import 'pkg.Bar', 'pkg.Baz'.")!>constantImports<!>()
    <!DEPRECATION("fun namedThenPositionalImports(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>namedThenPositionalImports<!>()
    <!DEPRECATION("fun emptyImports(): Unit;  m. Replace with 'bar()'.")!>emptyImports<!>()
    <!DEPRECATION("fun emptyImport(): Unit;  m. Replace with 'bar()' and import ''.")!>emptyImport<!>()
    <!DEPRECATION("fun qualifiedReplaceWith(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>qualifiedReplaceWith<!>()
    <!DEPRECATION("fun aliasedReplaceWith(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>aliasedReplaceWith<!>()
    <!DEPRECATION("fun emptyMessageWithImports(): Unit;  Replace with 'Bar()' and import 'pkg.Bar'.")!>emptyMessageWithImports<!>()
    <!DEPRECATION("fun messageWithExclamationMark(): Unit;  Use 'bar' instead!. Replace with 'Bar()' and import 'pkg.Bar'.")!>messageWithExclamationMark<!>()
    <!DEPRECATION("fun formatPatternLike(): Unit;  m. Replace with 'f({0}, '{1}')' and import 'p.{0}'.")!>formatPatternLike<!>()
    <!DEPRECATION("fun unmatchedBrace(): Unit;  m. Replace with '{'.")!>unmatchedBrace<!>()
}

// MODULE: m2(m1)
@Deprecated("m", ReplaceWith("Bar()", "pkg.Bar"), DeprecationLevel.ERROR)
fun errorWithImportsInSameModule() {}

fun test2() {
    <!DEPRECATION("fun positionalImports(): Unit;  m. Replace with 'Bar(Baz())' and import 'pkg.Bar', 'pkg.Baz'.")!>positionalImports<!>()
    <!DEPRECATION("fun spreadArrayOfImports(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>spreadArrayOfImports<!>()
    <!DEPRECATION("fun constantImports(): Unit;  m. Replace with 'Bar(Baz())' and import 'pkg.Bar', 'pkg.Baz'.")!>constantImports<!>()
    <!DEPRECATION("fun namedThenPositionalImports(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>namedThenPositionalImports<!>()
    <!DEPRECATION("fun emptyImports(): Unit;  m. Replace with 'bar()'.")!>emptyImports<!>()
    <!DEPRECATION("fun emptyImport(): Unit;  m. Replace with 'bar()' and import ''.")!>emptyImport<!>()
    <!DEPRECATION("fun qualifiedReplaceWith(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>qualifiedReplaceWith<!>()
    <!DEPRECATION("fun aliasedReplaceWith(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>aliasedReplaceWith<!>()
    <!DEPRECATION("fun emptyMessageWithImports(): Unit;  Replace with 'Bar()' and import 'pkg.Bar'.")!>emptyMessageWithImports<!>()
    <!DEPRECATION("fun messageWithExclamationMark(): Unit;  Use 'bar' instead!. Replace with 'Bar()' and import 'pkg.Bar'.")!>messageWithExclamationMark<!>()
    <!DEPRECATION_ERROR("fun errorWithImports(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>errorWithImports<!>()
    <!DEPRECATION_ERROR("fun errorWithImportsInSameModule(): Unit;  m. Replace with 'Bar()' and import 'pkg.Bar'.")!>errorWithImportsInSameModule<!>()
    <!DEPRECATION("fun formatPatternLike(): Unit;  m. Replace with 'f({0}, '{1}')' and import 'p.{0}'.")!>formatPatternLike<!>()
    <!DEPRECATION("fun unmatchedBrace(): Unit;  m. Replace with '{'.")!>unmatchedBrace<!>()
}

/* GENERATED_FIR_TAGS: collectionLiteral, functionDeclaration, propertyDeclaration, stringLiteral, typeAliasDeclaration */
