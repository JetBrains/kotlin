package pkg.stdlib

import kotlin.time.Instant

// Exposing stdlib Appendable, StringBuilder, and Instant in the public API forces ObjCExport
// to emit them in the framework header. Their overloaded methods (append, insert,
// appendRange, insertRange, Instant.Companion.fromEpochSeconds) and StringBuilder(content: ...)
// constructors collide on ObjC selectors and must not fail under
// -Xbinary=objcExportErrorOnNameCollisions=true.
fun useAppendable(a: Appendable): Appendable = a

fun useStringBuilder(sb: StringBuilder): StringBuilder = sb

fun useInstant(instant: Instant): Instant = instant
