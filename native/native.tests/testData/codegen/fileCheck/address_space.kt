// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs
// FREE_COMPILER_ARGS: -opt-in=kotlin.experimental.ExperimentalNativeApi

import kotlin.native.NoInline

class A(val x: Int)

val staticText: String = "OK"

// CHECK-AS1-DAG: @"kvar:staticText#internal" = internal global ptr addrspace(1) addrspacecast (ptr [[STATIC_OBJECT:@[0-9]+]] to ptr addrspace(1))
// CHECK-AS1-DAG: [[STATIC_OBJECT]] = internal unnamed_addr constant
// CHECK-AS1-LABEL: define ptr addrspace(1) @"kfun:#<get-staticText>(){}kotlin.String"(
// CHECK-AS1-SAME: ptr {{%[0-9]+}}
// CHECK-AS1: load ptr addrspace(1), ptr @"kvar:staticText#internal"

// CHECK-AS0-DAG: @"kvar:staticText#internal" = internal global ptr [[STATIC_OBJECT:@[0-9]+]]
// CHECK-AS0-DAG: [[STATIC_OBJECT]] = internal unnamed_addr constant
// CHECK-AS0-LABEL: define ptr @"kfun:#<get-staticText>(){}kotlin.String"(
// CHECK-AS0-SAME: ptr {{%[0-9]+}}
// CHECK-AS0: load ptr, ptr @"kvar:staticText#internal"

// CHECK-AS1-LABEL: define ptr addrspace(1) @"kfun:#identity(A){}A"(ptr addrspace(1)
// CHECK-AS0-LABEL: define ptr @"kfun:#identity(A){}A"(ptr
@NoInline
fun identity(a: A): A = a

// CHECK-AS1-LABEL: define i32 @"kfun:#field(A){}kotlin.Int"(ptr addrspace(1)
// CHECK-AS0-LABEL: define i32 @"kfun:#field(A){}kotlin.Int"(ptr
@NoInline
fun field(a: A): Int = a.x

fun box(): String {
    val a = A(7)
    if (field(identity(a)) != 7) return "FAIL"
    return staticText
}
