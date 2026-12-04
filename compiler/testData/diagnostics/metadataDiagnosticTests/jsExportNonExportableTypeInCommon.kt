// METADATA_TARGET_PLATFORMS: JVM, JS
// LANGUAGE: +MultiPlatformProjects
// OPT_IN: kotlin.js.ExperimentalJsExport
// WITH_STDLIB
// ISSUE: KT-85629, KT-90220
import kotlin.js.JsExport

@JsExport
interface A {
    <!NON_EXPORTABLE_TYPE!>val b: B<!>
    val c: C
}

interface B

expect class C
