; Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
; Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

; Stable Rust supports cleanup on a C-unwind edge but cannot express a
; typed Itanium catch. Keep only the landing pads here. Both callbacks
; inline into their callers at link time and use Kotlin's native personality.
; Preserve the strong RTTI exported by the stock runtime for compiled
; Kotlin catches and dynamic caches. A trivial class has no key function
; and clang emits hidden RTTI on Apple arm64. This is the Itanium layout
; of a class with no bases. Its type_info vptr skips offset-to-top and RTTI.
@_ZTVN10__cxxabiv117__class_type_infoE = external global [0 x ptr]
@_ZTS18ExceptionObjHolder = constant [21 x i8] c"18ExceptionObjHolder\00", align 1
@_ZTI18ExceptionObjHolder = constant { ptr, ptr } { ptr getelementptr inbounds (ptr, ptr @_ZTVN10__cxxabiv117__class_type_infoE, i64 2), ptr @_ZTS18ExceptionObjHolder }, align 8

declare i32 @__gxx_personality_v0(...)
declare i32 @llvm.eh.typeid.for.p0(ptr) nounwind memory(none)
declare ptr @__cxa_begin_catch(ptr) nounwind

; A non-null result hands an active catch to exceptions.rs::Caught.
; The ABI keeps the stable root alive until its matching __cxa_end_catch.
; A foreign exception bypasses this handler entirely.
define ptr @Kotlin_Rust_catchKotlin(ptr %callback, ptr %arg) alwaysinline personality ptr @__gxx_personality_v0 {
entry:
  invoke void %callback(ptr %arg) to label %ok unwind label %caught
ok:
  ret ptr null
caught:
  ; Inlining into a worker with a state guard can add a cleanup to
  ; this landing pad. A foreign exception must run the caller's cleanup
  ; without being interpreted as an ExceptionObjHolder.
  %lp = landingpad { ptr, i32 } catch ptr @_ZTI18ExceptionObjHolder
  %selector = extractvalue { ptr, i32 } %lp, 1
  %type = call i32 @llvm.eh.typeid.for.p0(ptr @_ZTI18ExceptionObjHolder)
  %matches = icmp eq i32 %selector, %type
  br i1 %matches, label %handle, label %foreign
foreign:
  resume { ptr, i32 } %lp
handle:
  %record = extractvalue { ptr, i32 } %lp, 0
  %holder = call ptr @__cxa_begin_catch(ptr %record)
  ret ptr %holder
}

; Begin the catch so the failure handler can inspect the original Kotlin
; or foreign exception. The caller supplies either std::terminate or abort.
define void @Kotlin_Rust_invokeOrFail(ptr %callback, ptr %arg, ptr %fail) alwaysinline nounwind personality ptr @__gxx_personality_v0 {
entry:
  invoke void %callback(ptr %arg) to label %ok unwind label %failed
ok:
  ret void
failed:
  %lp = landingpad { ptr, i32 } catch ptr null
  %record = extractvalue { ptr, i32 } %lp, 0
  call ptr @__cxa_begin_catch(ptr %record)
  call void %fail() noreturn nounwind
  unreachable
}
