/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// Native block entry points use AS0. Kotlin function implementations use AS1.
// CHECK-DAG: define internal ptr @invokeBlock1(ptr %0, ptr %1)
// CHECK-DAG: define internal ptr @convertFunction1(ptr %0)
// CHECK-DAG: define internal ptr addrspace(1) @convertBlock1(ptr %0, ptr %1)
// CHECK-DAG: define internal ptr addrspace(1) @invokeFunction1(ptr addrspace(1) %0, ptr addrspace(1) %1, ptr %2)

fun echoBlock(block: (Any?) -> Any?): (Any?) -> Any? = block

fun identity(value: Any?): Any? = value

// The ObjC bridge accepts AS0, converts the argument to a Kotlin AS1 reference,
// and invokes the Kotlin function with its AS1 return and AS0 return slot.
// CHECK-LABEL: ptr @"objc2kotlin_kfun:#identity(kotlin.Any?){}kotlin.Any?"(ptr %0, ptr %1, ptr %2)
// CHECK: [[OBJC_RESULT:%[0-9a-z_.]+]] = {{call|invoke}} ptr @Kotlin_ObjCExport_refFromObjC(ptr {{(noundef )?}}%2, ptr {{(noundef )?}}{{%[0-9a-z_.]+}})
// CHECK: [[KOTLIN_ARG:%[0-9a-z_.]+]] = addrspacecast ptr [[OBJC_RESULT]] to ptr addrspace(1)
// CHECK: invoke ptr addrspace(1) @"kfun:#identity(kotlin.Any?){}kotlin.Any?"(ptr addrspace(1) [[KOTLIN_ARG]], ptr {{%[0-9a-z_.]+}})
