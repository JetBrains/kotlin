; OPT: --passes=kotlin-calls-checker

target triple = "x86_64-pc-windows-msvc"

declare i32 @__CxxFrameHandler3(...)
declare void @mayThrow()
declare void @externalFunction()

; The check and the original call must execute in the same funclet.
; CHECK-LABEL: define void @withCatch(
; CHECK: %cp = catchpad
; CHECK-NEXT: call void @Kotlin_callsChecker_check({{.*}}) [ "funclet"(token %cp) ]
; CHECK-NEXT: call void @externalFunction() [ "funclet"(token %cp) ]
define void @withCatch() personality ptr @__CxxFrameHandler3 {
  invoke void @mayThrow() to label %done unwind label %dispatch
dispatch:
  %cs = catchswitch within none [label %handler] unwind to caller
handler:
  %cp = catchpad within %cs [ptr null, i32 64, ptr null]
  call void @externalFunction() [ "funclet"(token %cp) ]
  catchret from %cp to label %done
done:
  ret void
}

; CHECK-LABEL: define void @withCleanup(
; CHECK: %cp = cleanuppad
; CHECK-NEXT: call void @Kotlin_callsChecker_check({{.*}}) [ "funclet"(token %cp) ]
; CHECK-NEXT: call void @externalFunction() [ "funclet"(token %cp) ]
define void @withCleanup() personality ptr @__CxxFrameHandler3 {
  invoke void @mayThrow() to label %done unwind label %cleanup
cleanup:
  %cp = cleanuppad within none []
  call void @externalFunction() [ "funclet"(token %cp) ]
  cleanupret from %cp unwind to caller
done:
  ret void
}
