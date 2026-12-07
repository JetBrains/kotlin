// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +RichErrors +CompanionBlocks +CompanionExtensions
// ISSUE: KT-92418

error class Err
error class E2
object O

typealias R = Int | Err

companion fun (Int | Err).f1() {}
companion fun (Int | Err | E2).f2() {}
companion fun (Err | E2).f3() {}
companion fun R.f4() {}
companion fun (R | E2).f5() {}
companion fun (List<Int> | Err).f6() {}
companion fun (O | Err).f7() {}
companion fun <T> (T | Err).f8() {}
companion fun <!COMPANION_EXTENSION_NULLABLE_RECEIVER!>(Int? | Err)<!>.f9() {}
companion fun <!COMPANION_EXTENSION_NULLABLE_RECEIVER!>(Int | Err)?<!>.f10() {}
companion val (Int | Err).p1: Int get() = 1
companion operator fun (Int | Err).invoke() {}

companion fun Err.ok1() {}
companion fun Int.ok2(x: Int | Err): Int | Err = x
fun (Int | Err).ok3() {}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, getter, integerLiteral,
nullableType, objectDeclaration, propertyDeclaration, propertyWithExtensionReceiver, typeAliasDeclaration, typeParameter */
