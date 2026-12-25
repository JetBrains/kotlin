; OPT: --passes=kotlin-calls-checker

target triple = "x86_64-pc-windows-msvc"

declare ptr @"??2@YAPEAX_K@Z"(i64)
declare void @"??3@YAXPEAX_K@Z"(ptr, i64)
declare void @llvm.va_start.p0(ptr)
declare void @llvm.va_end.p0(ptr)
declare i32 @__stdio_common_vsprintf(i64, ptr, i64, ptr, ptr, ptr)
declare void @Sleep(i32)
declare void @_CxxThrowException(ptr, ptr)
declare void @terminate()
declare void @"?__ExceptionPtrCreate@@YAXPEAX@Z"(ptr)
declare void @"?__ExceptionPtrCurrentException@@YAXPEAX@Z"(ptr)
declare i1 @"?__ExceptionPtrToBool@@YA_NPEBX@Z"(ptr)
declare void @"?__ExceptionPtrCopy@@YAXPEAXPEBX@Z"(ptr, ptr)
declare void @"?__ExceptionPtrRethrow@@YAXPEBX@Z"(ptr)
declare void @"?__ExceptionPtrDestroy@@YAXPEAX@Z"(ptr)

; MSVC implements snprintf with a call to the CRT. Initialization,
; formatting a stack trace and throwing must all work in runnable state.
; A blocking Windows API call must still be checked.
; CHECK-LABEL: define void @runtime(
; CHECK-NOT: @Kotlin_callsChecker_check
; CHECK: call void @llvm.va_end.p0
; CHECK-NEXT: call void @Kotlin_callsChecker_check({{.*}}ptr @Sleep)
; CHECK-NEXT: call void @Sleep(
; CHECK-NEXT: call void @_CxxThrowException(
; CHECK-NEXT: unreachable
define void @runtime(ptr %fmt, ...) {
  %buf = call ptr @"??2@YAPEAX_K@Z"(i64 32)
  %args = alloca ptr
  call void @llvm.va_start.p0(ptr %args)
  call i32 @__stdio_common_vsprintf(i64 0, ptr %buf, i64 32, ptr %fmt, ptr null, ptr %args)
  call void @"??3@YAXPEAX_K@Z"(ptr %buf, i64 32)
  call void @llvm.va_end.p0(ptr %args)
  call void @Sleep(i32 1)
  call void @_CxxThrowException(ptr null, ptr null)
  unreachable
}

; CHECK-LABEL: define void @foreignException(
; CHECK-NEXT: call void @terminate()
define void @foreignException() {
  call void @terminate()
  unreachable
}

; CHECK-LABEL: define void @terminateHandler(
; CHECK-NOT: @Kotlin_callsChecker_check
; CHECK: unreachable
define void @terminateHandler(ptr %exception, ptr %copy) {
  call void @"?__ExceptionPtrCreate@@YAXPEAX@Z"(ptr %exception)
  call void @"?__ExceptionPtrCurrentException@@YAXPEAX@Z"(ptr %exception)
  call i1 @"?__ExceptionPtrToBool@@YA_NPEBX@Z"(ptr %exception)
  call void @"?__ExceptionPtrCopy@@YAXPEAXPEBX@Z"(ptr %copy, ptr %exception)
  call void @"?__ExceptionPtrDestroy@@YAXPEAX@Z"(ptr %exception)
  call void @"?__ExceptionPtrRethrow@@YAXPEBX@Z"(ptr %copy)
  unreachable
}
