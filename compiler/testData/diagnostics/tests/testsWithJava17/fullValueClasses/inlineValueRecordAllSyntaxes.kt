// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: -ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms
// LANGUAGE_FEATURE_TOGGLED: FullValueClasses
// JVM_TARGET: 17
// WITH_STDLIB

import kotlin.jvm.JvmRecord

<!NON_DATA_VALUE_CLASS_JVM_RECORD!>@JvmRecord<!>
inline value class InlineRecord(val x: Int)

<!NON_DATA_VALUE_CLASS_JVM_RECORD!>@JvmRecord<!>
<!INLINE_CLASS_DEPRECATED!>inline<!> class OldInlineRecord(val x: Int)

<!NON_DATA_VALUE_CLASS_JVM_RECORD!>@JvmRecord<!>
@JvmInline
value class JvmInlineRecord(val x: Int)

fun f(r: InlineRecord): java.lang.Record = <!RETURN_TYPE_MISMATCH!>r<!>
fun g(r: OldInlineRecord): java.lang.Record = <!RETURN_TYPE_MISMATCH!>r<!>

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration, primaryConstructor, propertyDeclaration */
