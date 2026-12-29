; OPT: --passes=kotlin-calls-checker

; CHECK: @0 = private constant [18 x i8] c"callInCatchFunclet\00"
; CHECK: @1 = private constant [17 x i8] c"externalFunction\00"
; CHECK: @2 = private constant [20 x i8] c"callInCleanupFunclet\00"

declare i32 @__CxxFrameHandler3(...)
declare void @externalFunction()
declare void @Kotlin_terminateFromWinEH()

define void @knownFunction() {
  ret void
}

; CHECK: define void @callInCatchFunclet() personality ptr @__CxxFrameHandler3 {
define void @callInCatchFunclet() personality ptr @__CxxFrameHandler3 {
entry:
  invoke void @knownFunction()
          to label %exit unwind label %catch.dispatch

catch.dispatch:
  %cs = catchswitch within none [label %catch] unwind to caller

catch:
; CHECK: catch:
; CHECK-NEXT: %pad = catchpad within %cs [ptr null, i32 64, ptr null]
; CHECK-NEXT: call void @Kotlin_callsChecker_check(ptr @0, ptr @1, ptr @externalFunction) [ "funclet"(token %pad) ]
; CHECK-NEXT: call void @externalFunction() [ "funclet"(token %pad) ]
; CHECK-NEXT: call void @Kotlin_terminateFromWinEH() [ "funclet"(token %pad) ]
  %pad = catchpad within %cs [ptr null, i32 64, ptr null]
  call void @externalFunction() [ "funclet"(token %pad) ]
  call void @Kotlin_terminateFromWinEH() [ "funclet"(token %pad) ]
  catchret from %pad to label %exit

exit:
  ret void
}

; CHECK: define void @callInCleanupFunclet() personality ptr @__CxxFrameHandler3 {
define void @callInCleanupFunclet() personality ptr @__CxxFrameHandler3 {
entry:
  invoke void @knownFunction()
          to label %exit unwind label %cleanup

cleanup:
; CHECK: cleanup:
; CHECK-NEXT: %pad = cleanuppad within none []
; CHECK-NEXT: call void @Kotlin_callsChecker_check(ptr @2, ptr @1, ptr @externalFunction) [ "funclet"(token %pad) ]
; CHECK-NEXT: call void @externalFunction() [ "funclet"(token %pad) ]
  %pad = cleanuppad within none []
  call void @externalFunction() [ "funclet"(token %pad) ]
  cleanupret from %pad unwind to caller

exit:
  ret void
}
