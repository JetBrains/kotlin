// LANGUAGE: +MultiPlatformProjects
// DONT_TARGET_EXACT_BACKEND: NATIVE
// ISSUE: KT-89466

// SKIP_IR_DESERIALIZATION_CHECKS
// ISSUE: KT-91417
// ^^^ Due to the changes in IR linking, class `Some` from `lib-common` remains in the deserialized IR, and the one from `app-platform`
//     becomes shadowed. Thus, difference in IR dumps before serialization and after deserialization.

// MODULE: lib-common
class Some

// MODULE: lib-platform()()(lib-common)

// MODULE: app-common(lib-common)
fun test(s: Some) {}

// MODULE: app-platform(lib-platform)()(app-common)
class Some

fun box(): String {
    return "OK"
}
