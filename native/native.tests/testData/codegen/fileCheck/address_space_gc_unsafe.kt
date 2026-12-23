// TARGET_BACKEND: NATIVE
// FILECHECK_STAGE: CStubs

// CHECK-NOT: $adapter
// CHECK-NOT: declare ptr addrspace(1) @Kotlin_Array_get
// CHECK-NOT: $adapter
// CHECK-NOT: declare ptr addrspace(1) @Kotlin_Array_set

// CHECK-AS1-LABEL: define ptr addrspace(1) @"kfun:#read(kotlin.Array<kotlin.String>;kotlin.Int){}kotlin.String"
// CHECK-AS1-SAME: (ptr addrspace(1) [[array:%[0-9]+]], i32 [[index:%[0-9]+]], ptr {{%[0-9]+}})
// CHECK-AS1: store ptr addrspace(1) [[array]], ptr [[arraySlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS1: store i32 [[index]], ptr [[indexSlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS1: [[arrayAs1:%[0-9]+]] = load ptr addrspace(1), ptr [[arraySlot]]
// CHECK-AS1: [[indexValue:%[0-9]+]] = load i32, ptr [[indexSlot]]
// CHECK-AS1: [[arrayAs0:%[0-9]+]] = addrspacecast ptr addrspace(1) [[arrayAs1]] to ptr
// CHECK-AS1: [[resultAs0:%[0-9]+]] = call ptr @Kotlin_Array_get(ptr [[arrayAs0]], i32 [[indexValue]], ptr {{%[0-9]+}})
// CHECK-AS1: addrspacecast ptr [[resultAs0]] to ptr addrspace(1)

// CHECK-AS0-LABEL: define ptr @"kfun:#read(kotlin.Array<kotlin.String>;kotlin.Int){}kotlin.String"
// CHECK-AS0-SAME: (ptr [[array:%[0-9]+]], i32 [[index:%[0-9]+]], ptr {{%[0-9]+}})
// CHECK-AS0: store ptr [[array]], ptr [[arraySlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS0: store i32 [[index]], ptr [[indexSlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS0: [[arrayValue:%[0-9]+]] = load ptr, ptr [[arraySlot]]
// CHECK-AS0: [[indexValue:%[0-9]+]] = load i32, ptr [[indexSlot]]
// CHECK-AS0: call ptr @Kotlin_Array_get(ptr [[arrayValue]], i32 [[indexValue]], ptr {{%[0-9]+}})
fun read(array: Array<String>, index: Int): String = array[index]

// CHECK-AS1-LABEL: define void @"kfun:#write(kotlin.Array<kotlin.String>;kotlin.Int;kotlin.String){}"
// CHECK-AS1-SAME: (ptr addrspace(1) [[array:%[0-9]+]], i32 [[index:%[0-9]+]], ptr addrspace(1) [[value:%[0-9]+]])
// CHECK-AS1: store ptr addrspace(1) [[array]], ptr [[arraySlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS1: store i32 [[index]], ptr [[indexSlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS1: store ptr addrspace(1) [[value]], ptr [[valueSlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS1: [[arrayAs1:%[0-9]+]] = load ptr addrspace(1), ptr [[arraySlot]]
// CHECK-AS1: [[indexValue:%[0-9]+]] = load i32, ptr [[indexSlot]]
// CHECK-AS1: [[valueAs1:%[0-9]+]] = load ptr addrspace(1), ptr [[valueSlot]]
// CHECK-AS1: [[arrayAs0:%[0-9]+]] = addrspacecast ptr addrspace(1) [[arrayAs1]] to ptr
// CHECK-AS1: [[valueAs0:%[0-9]+]] = addrspacecast ptr addrspace(1) [[valueAs1]] to ptr
// CHECK-AS1: call void @Kotlin_Array_set(ptr [[arrayAs0]], i32 [[indexValue]], ptr [[valueAs0]])

// CHECK-AS0-LABEL: define void @"kfun:#write(kotlin.Array<kotlin.String>;kotlin.Int;kotlin.String){}"
// CHECK-AS0-SAME: (ptr [[array:%[0-9]+]], i32 [[index:%[0-9]+]], ptr [[value:%[0-9]+]])
// CHECK-AS0: store ptr [[array]], ptr [[arraySlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS0: store i32 [[index]], ptr [[indexSlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS0: store ptr [[value]], ptr [[valueSlot:%[0-9a-zA-Z_.-]+]]
// CHECK-AS0: [[arrayValue:%[0-9]+]] = load ptr, ptr [[arraySlot]]
// CHECK-AS0: [[indexValue:%[0-9]+]] = load i32, ptr [[indexSlot]]
// CHECK-AS0: [[valueValue:%[0-9]+]] = load ptr, ptr [[valueSlot]]
// CHECK-AS0: call void @Kotlin_Array_set(ptr [[arrayValue]], i32 [[indexValue]], ptr [[valueValue]])
fun write(array: Array<String>, index: Int, value: String) {
    array[index] = value
}

// CHECK-AS1-LABEL: define ptr addrspace(1) @"kfun:#box(){}kotlin.String"
// CHECK-AS0-LABEL: define ptr @"kfun:#box(){}kotlin.String"
// CHECK-NOT: $adapter
fun box(): String {
    val array = arrayOf("FAIL")
    write(array, 0, "OK")
    return read(array, 0)
}

// CHECK-DAG: declare ptr @Kotlin_Array_get(ptr, i32, ptr)
// CHECK-DAG: declare void @Kotlin_Array_set(ptr, i32, ptr)
