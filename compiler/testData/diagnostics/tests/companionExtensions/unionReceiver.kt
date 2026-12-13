// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE: +RichErrors +CompanionBlocks +CompanionExtensions
// ISSUE: KT-92418

error class Err
error class E2
object O

typealias R = Int | Err

companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(Int | Err)<!>.f1() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(Int | Err | E2)<!>.f2() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(Err | E2)<!>.f3() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>R<!>.f4() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(R | E2)<!>.f5() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(List<Int> | Err)<!>.f6() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(O | Err)<!>.f7() {}
companion fun <T> <!COMPANION_EXTENSION_UNION_RECEIVER!>(T | Err)<!>.f8() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(Int? | Err)<!>.f9() {}
companion fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(Int | Err)?<!>.f10() {}
companion val <!COMPANION_EXTENSION_UNION_RECEIVER!>(Int | Err)<!>.p1: Int get() = 1
companion operator fun <!COMPANION_EXTENSION_UNION_RECEIVER!>(Int | Err)<!>.invoke() {}

companion fun Err.ok1() {}
companion fun Int.ok2(x: Int | Err): Int | Err = x
fun (Int | Err).ok3() {}

/* GENERATED_FIR_TAGS: classDeclaration, funWithExtensionReceiver, functionDeclaration, getter, integerLiteral,
nullableType, objectDeclaration, propertyDeclaration, propertyWithExtensionReceiver, typeAliasDeclaration, typeParameter */
