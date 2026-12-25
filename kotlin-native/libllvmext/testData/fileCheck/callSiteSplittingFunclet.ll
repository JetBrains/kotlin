; OPT: --passes=callsite-splitting

target triple = "x86_64-pc-windows-msvc"

declare i32 @__CxxFrameHandler3(...)
declare void @mayThrow()

@result = global i8 0

define void @use(i1 zeroext %value) noinline {
  %byte = zext i1 %value to i8
  store volatile i8 %byte, ptr @result
  ret void
}

; Duplicating @use before catchret would introduce a call without a "funclet"
; bundle, which LLVM considers unreachable inside a catch handler.
; CHECK-LABEL: define void @withCatch(
; CHECK: %cp = catchpad
; CHECK-NEXT: catchret from %cp to label %cont
; CHECK: %caught = phi i1
; CHECK-NEXT: call void @use(i1 zeroext %caught)
define void @withCatch() personality ptr @__CxxFrameHandler3 {
entry:
  invoke void @mayThrow() to label %cont unwind label %dispatch
dispatch:
  %cs = catchswitch within none [label %pad] unwind to caller
pad:
  %cp = catchpad within %cs [ptr null, i32 64, ptr null]
  catchret from %cp to label %cont
cont:
  %caught = phi i1 [ false, %entry ], [ true, %pad ]
  call void @use(i1 zeroext %caught)
  ret void
}

; Ordinary functions in the same module still benefit from call site splitting.
; CHECK-LABEL: define void @ordinary(
; CHECK-DAG: call void @use(i1 zeroext true)
; CHECK-DAG: call void @use(i1 zeroext false)
define void @ordinary(i1 %condition) {
entry:
  br i1 %condition, label %left, label %right
left:
  br label %cont
right:
  br label %cont
cont:
  %value = phi i1 [ true, %left ], [ false, %right ]
  call void @use(i1 zeroext %value)
  ret void
}
